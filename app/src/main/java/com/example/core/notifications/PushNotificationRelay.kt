package com.example.core.notifications

import android.util.Log
import com.example.BuildConfig
import com.example.core.config.MioConstants
import com.example.data.model.CallStatus
import com.example.data.model.CallTransport
import com.example.data.model.CallType
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

sealed class DiagnosticPingResult {
  data class Sent(val messageId: String?) : DiagnosticPingResult()
  data class NotDelivered(val reason: String) : DiagnosticPingResult()
  data class Error(val message: String) : DiagnosticPingResult()
}

interface PushNotificationRelay {
  suspend fun notifyNewMessage(
    chatId: String,
    recipientUid: String,
    messageId: String,
    isMood: Boolean,
    moodId: String?,
    messageKind: String? = null,
  )

  suspend fun notifyIncomingCall(
    callId: String,
    chatId: String,
    recipientUid: String,
    callType: CallType,
    transport: CallTransport,
  )

  suspend fun notifyCallEnded(
    callId: String,
    chatId: String,
    recipientUid: String,
    reason: CallStatus,
  )

  suspend fun notifyCallSignal(
    callId: String,
    sessionId: String,
    chatId: String,
    recipientUid: String,
    signalKind: com.example.data.model.CallSignalKind,
    transport: CallTransport,
    seq: Long = 0L,
    sdpType: String = "",
    sdp: String = "",
    sdpMid: String = "",
    sdpMLineIndex: Int = 0,
    candidate: String = "",
    callStatus: CallStatus? = null,
  ) {}

  suspend fun sendDiagnosticPing(): DiagnosticPingResult
}

/**
 * Relays content-free push wake requests to Mio's Vercel /api/notify endpoint so
 * killed/locked Android devices wake immediately via high-priority data-only FCM.
 */
class OkHttpPushNotificationRelay(
  private val httpClient: OkHttpClient = defaultClient(),
  private val authProvider: () -> FirebaseAuth = { Firebase.auth },
  private val endpointUrl: String? = resolveEndpointUrl(),
  private val idTokenProvider: suspend () -> String? = {
    runCatching {
      authProvider().currentUser?.getIdToken(false)?.await()?.token
    }.getOrNull()
  },
) : PushNotificationRelay {

  override suspend fun notifyNewMessage(
    chatId: String,
    recipientUid: String,
    messageId: String,
    isMood: Boolean,
    moodId: String?,
    messageKind: String?,
  ) {
    if (!MioConstants.SAFE_ID_REGEX.matches(chatId) || !MioConstants.SAFE_ID_REGEX.matches(recipientUid)) {
      return
    }
    val resolvedKind = messageKind ?: if (isMood) "mood" else "text"
    val payload = JSONObject().apply {
      put("type", "new_message")
      put("chatId", chatId)
      put("recipientUid", recipientUid)
      put("messageId", messageId)
      put("messageKind", resolvedKind)
      if (!moodId.isNullOrBlank()) put("moodId", moodId)
    }
    postPushJson(payload)
  }

  override suspend fun notifyIncomingCall(
    callId: String,
    chatId: String,
    recipientUid: String,
    callType: CallType,
    transport: CallTransport,
  ) {
    if (
      !MioConstants.SAFE_ID_REGEX.matches(callId) ||
      !MioConstants.SAFE_ID_REGEX.matches(chatId) ||
      !MioConstants.SAFE_ID_REGEX.matches(recipientUid)
    ) {
      return
    }
    val payload = JSONObject().apply {
      put("type", "incoming_call")
      put("callId", callId)
      put("chatId", chatId)
      put("recipientUid", recipientUid)
      put("callType", callType.wire)
      put("transport", if (transport == CallTransport.FIRESTORE) "firestore" else "rtdb")
    }
    postPushJson(payload)
  }

  override suspend fun notifyCallEnded(
    callId: String,
    chatId: String,
    recipientUid: String,
    reason: CallStatus,
  ) {
    if (
      !MioConstants.SAFE_ID_REGEX.matches(callId) ||
      !MioConstants.SAFE_ID_REGEX.matches(chatId) ||
      !MioConstants.SAFE_ID_REGEX.matches(recipientUid)
    ) {
      return
    }
    val payload = JSONObject().apply {
      put("type", "call_ended")
      put("callId", callId)
      put("chatId", chatId)
      put("recipientUid", recipientUid)
      put("reason", reason.wire)
    }
    postPushJson(payload)
  }

  override suspend fun notifyCallSignal(
    callId: String,
    sessionId: String,
    chatId: String,
    recipientUid: String,
    signalKind: com.example.data.model.CallSignalKind,
    transport: CallTransport,
    seq: Long,
    sdpType: String,
    sdp: String,
    sdpMid: String,
    sdpMLineIndex: Int,
    candidate: String,
    callStatus: CallStatus?,
  ) {
    if (
      !signalKind.isFcmDeliverable ||
      !MioConstants.SAFE_ID_REGEX.matches(callId) ||
      !MioConstants.SAFE_ID_REGEX.matches(chatId) ||
      !MioConstants.SAFE_ID_REGEX.matches(recipientUid)
    ) {
      return
    }
    val payload = JSONObject().apply {
      put("type", "call_signal")
      put("callId", callId)
      if (MioConstants.SAFE_ID_REGEX.matches(sessionId)) {
        put("sessionId", sessionId)
      }
      put("chatId", chatId)
      put("recipientUid", recipientUid)
      put("signalKind", signalKind.wire)
      put("transport", if (transport == CallTransport.FIRESTORE) "firestore" else "rtdb")
      put("seq", seq.toString())
      if (sdp.isNotBlank()) {
        if (sdp.length <= MioConstants.CALL_SIGNAL_MAX_INLINE_SDP_CHARS) {
          put("sdpType", sdpType.take(16))
          put("sdp", sdp)
        } else {
          put("sdpType", sdpType.take(16))
          put("sdpOmitted", "1")
        }
      }
      if (candidate.isNotBlank() && candidate.length <= 512) {
        put("sdpMid", sdpMid.take(64))
        put("sdpMLineIndex", sdpMLineIndex.coerceAtLeast(0).toString())
        put("candidate", candidate)
      }
      if (callStatus != null) {
        put("callStatus", callStatus.wire)
      }
    }
    postPushJson(payload)
  }

  override suspend fun sendDiagnosticPing(): DiagnosticPingResult {
    val url = endpointUrl
      ?: return DiagnosticPingResult.Error("Push backend URL is not configured yet (set BACKEND_PUSH_URL in AI Studio Secrets).")
    val token = idTokenProvider()?.takeIf { it.isNotBlank() }
      ?: return DiagnosticPingResult.Error("Sign in with Google first to test push notifications.")

    val payload = JSONObject().apply {
      put("type", "ping")
      put("pingId", System.currentTimeMillis().toString())
    }

    return executeRequest(url, token, payload).fold(
      onSuccess = { json ->
        val sent = json.optBoolean("sent", false)
        if (sent) {
          DiagnosticPingResult.Sent(json.optString("messageId").takeIf { it.isNotBlank() })
        } else {
          DiagnosticPingResult.NotDelivered(json.optString("reason").ifBlank { "not_delivered" })
        }
      },
      onFailure = { err ->
        DiagnosticPingResult.Error(err.message ?: "Push relay request failed.")
      },
    )
  }

  private suspend fun postPushJson(payload: JSONObject) {
    val url = endpointUrl ?: return
    val token = idTokenProvider()?.takeIf { it.isNotBlank() } ?: return

    executeRequest(url, token, payload).onFailure { err ->
      Log.w(TAG, "Push relay skipped: ${err.javaClass.simpleName}")
    }
  }

  private suspend fun executeRequest(
    url: String,
    idToken: String,
    payload: JSONObject,
  ): Result<JSONObject> = withContext(Dispatchers.IO) {
    val bodyBytes = payload.toString().toRequestBody(JSON_MEDIA_TYPE)
    val request = Request.Builder()
      .url(url)
      .header("Authorization", "Bearer $idToken")
      .header("Content-Type", "application/json")
      .post(bodyBytes)
      .build()

    var lastError: Exception? = null
    repeat(2) { attempt ->
      try {
        httpClient.newCall(request).execute().use { response ->
          val raw = response.body?.string().orEmpty()
          if (response.isSuccessful) {
            val json = runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
            return@withContext Result.success(json)
          }
          val msg = runCatching {
            JSONObject(raw).optString("error").ifBlank { "HTTP ${response.code}" }
          }.getOrDefault("HTTP ${response.code}")
          if (response.code in 500..599 && attempt == 0) {
            lastError = IOException(msg)
          } else {
            return@withContext Result.failure(IllegalStateException(msg))
          }
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: IOException) {
        lastError = e
      }
      if (attempt == 0) {
        delay(RETRY_DELAY_MS)
      }
    }
    Result.failure(lastError ?: IOException("Network error contacting push relay"))
  }

  companion object {
    private const val TAG = "MioPushRelay"
    private const val RETRY_DELAY_MS = 350L
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    private fun defaultClient(): OkHttpClient {
      return OkHttpClient.Builder()
        .connectTimeout(MioConstants.PUSH_HTTP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .readTimeout(MioConstants.PUSH_HTTP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .writeTimeout(MioConstants.PUSH_HTTP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .build()
    }

    /**
     * Resolves the HTTPS /api/notify endpoint cleanly from BACKEND_PUSH_URL or,
     * if unset, automatically derives it when BACKEND_TURN_FUNCTION_URL points to /api/turn.
     * Supports bare Vercel root URLs (automatically appending /api/notify) and ignores placeholders.
     */
    fun resolveEndpointUrl(
      explicitPushUrl: String = BuildConfig.BACKEND_PUSH_URL,
      turnFunctionUrl: String = BuildConfig.BACKEND_TURN_FUNCTION_URL,
    ): String? {
      normalizeHttpsUrl(explicitPushUrl)?.let { normalized ->
        val uri = runCatching { java.net.URI(normalized) }.getOrNull() ?: return@let null
        val path = uri.path.orEmpty().trimEnd('/')
        return when {
          path.isEmpty() -> "$normalized/api/notify"
          path == "/api" -> "$normalized/notify"
          else -> normalized
        }
      }

      normalizeHttpsUrl(turnFunctionUrl)?.let { turnUrl ->
        if (turnUrl.endsWith("/api/turn")) {
          return turnUrl.removeSuffix("/api/turn") + "/api/notify"
        }
      }
      return null
    }

    private fun normalizeHttpsUrl(rawValue: String): String? {
      val cleaned = rawValue.trim().trim('"', '\'').trim().trimEnd('/')
      if (cleaned.isBlank() || !cleaned.startsWith("https://")) return null
      val uri = runCatching { java.net.URI(cleaned) }.getOrNull() ?: return null
      val host = uri.host?.lowercase().orEmpty()
      if (host.isBlank() || host == PLACEHOLDER_HOST || host == "example.com") return null
      return cleaned
    }

    private const val PLACEHOLDER_HOST = "your-vercel-app.vercel.app"
  }
}
