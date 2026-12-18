package com.example

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.core.calls.TelecomCallBridge
import com.example.core.config.FirebaseAppGuard
import com.example.core.notifications.MioNotificationHelper

class MioApplication : Application(), ImageLoaderFactory {
  override fun onCreate() {
    super.onCreate()
    FirebaseAppGuard.ensureInitialized(this)
    runCatching { MioNotificationHelper.ensureChannels(this) }
    runCatching { TelecomCallBridge.ensurePhoneAccountRegistered(this) }
  }

  override fun newImageLoader(): ImageLoader {
    return ImageLoader.Builder(this)
      .memoryCache {
        MemoryCache.Builder(this)
          .maxSizePercent(0.25)
          .build()
      }
      .diskCache {
        DiskCache.Builder()
          .directory(cacheDir.resolve("image_cache"))
          .maxSizeBytes(512L * 1024 * 1024)
          .build()
      }
      .crossfade(true)
      .respectCacheHeaders(false)
      .build()
  }
}

