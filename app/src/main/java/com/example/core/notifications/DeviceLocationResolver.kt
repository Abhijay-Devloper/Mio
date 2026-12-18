package com.example.core.notifications

import android.os.Build
import com.example.core.config.MioConstants
import com.example.core.config.MioCopy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Resolves real device model, OS version, and coarse IP/region location for
 * Instagram-style new device login security alerts without requesting GPS permission.
 */
object DeviceLocationResolver {

  private val httpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(MioConstants.LOCATION_LOOKUP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
      .readTimeout(MioConstants.LOCATION_LOOKUP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
      .callTimeout(MioConstants.LOCATION_LOOKUP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
      .build()
  }

  fun resolveDeviceModel(): String {
    val manufacturer = Build.MANUFACTURER.orEmpty().trim()
    val model = Build.MODEL.orEmpty().trim()
    val combined = when {
      model.isBlank() && manufacturer.isBlank() -> "Android device"
      model.startsWith(manufacturer, ignoreCase = true) -> model
      manufacturer.isBlank() -> model
      else -> "${manufacturer.replaceFirstChar { it.uppercaseChar() }} $model"
    }
    return combined.take(MioConstants.MAX_DEVICE_MODEL_LENGTH)
  }

  fun resolveOsVersion(): String {
    val rel = Build.VERSION.RELEASE.orEmpty().trim()
    val label = if (rel.isNotBlank()) "Android $rel" else "Android"
    return label.take(MioConstants.MAX_OS_VERSION_LENGTH)
  }

  /**
   * Resolves approximate city/region/country via HTTPS IP geolocation (`ipwho.is`),
   * falling back cleanly to the device's configured timezone/country locale when offline.
   */
  suspend fun resolveApproximateLocation(): String = withContext(Dispatchers.IO) {
    val ipLocation = runCatching {
      val request = Request.Builder()
        .url("https://ipwho.is/")
        .header("Accept", "application/json")
        .get()
        .build()
      httpClient.newCall(request).execute().use { response ->
        if (!response.isSuccessful) return@runCatching null
        val body = response.body?.string().orEmpty()
        if (body.isBlank()) return@runCatching null
        val json = JSONObject(body)
        if (!json.optBoolean("success", false)) return@runCatching null
        val city = json.optString("city").trim()
        val region = json.optString("region").trim()
        val country = json.optString("country").trim()
        val parts = listOf(city, region, country)
          .filter { it.isNotBlank() }
          .distinctBy { it.lowercase(Locale.ROOT) }
        if (parts.isEmpty()) null else parts.joinToString(", ")
      }
    }.getOrNull()

    val resolved = ipLocation?.takeIf { it.isNotBlank() } ?: resolveLocaleFallback()
    resolved.take(MioConstants.MAX_LOCATION_LABEL_LENGTH)
  }

  private fun resolveLocaleFallback(): String {
    val tzId = TimeZone.getDefault().id.orEmpty()
    val tzCity = tzId.substringAfter('/', missingDelimiterValue = "")
      .substringAfterLast('/')
      .replace('_', ' ')
      .trim()
    val country = Locale.getDefault().displayCountry.orEmpty().trim()
    val parts = listOf(tzCity, country)
      .filter { it.isNotBlank() }
      .distinctBy { it.lowercase(Locale.ROOT) }
    return if (parts.isEmpty()) {
      MioCopy.NOTIFICATIONS_LOCATION_UNKNOWN
    } else {
      parts.joinToString(", ")
    }
  }
}
