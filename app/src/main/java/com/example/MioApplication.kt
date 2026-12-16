package com.example

import android.app.Application
import com.example.core.calls.TelecomCallBridge
import com.example.core.config.FirebaseAppGuard
import com.example.core.notifications.MioNotificationHelper

class MioApplication : Application() {
  override fun onCreate() {
    super.onCreate()
    FirebaseAppGuard.ensureInitialized(this)
    runCatching { MioNotificationHelper.ensureChannels(this) }
    runCatching { TelecomCallBridge.ensurePhoneAccountRegistered(this) }
  }
}
