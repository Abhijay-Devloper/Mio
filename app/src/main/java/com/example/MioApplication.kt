package com.example

import android.app.Application
import com.example.core.calls.TelecomCallBridge
import com.example.core.notifications.MioNotificationHelper

class MioApplication : Application() {
  override fun onCreate() {
    super.onCreate()
    MioNotificationHelper.ensureChannels(this)
    TelecomCallBridge.ensurePhoneAccountRegistered(this)
  }
}
