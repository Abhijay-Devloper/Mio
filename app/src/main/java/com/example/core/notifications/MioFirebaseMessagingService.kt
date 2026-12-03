package com.example.core.notifications

import android.util.Log
import com.example.R
import com.example.core.calls.CallSessionHolder
import com.example.core.config.CatMood
import com.example.core.config.MioConstants
import com.example.data.local.MioPreferences
import com.example.data.model.CallStatus
import com.example.data.model.CallTransport
import com.example.data.model.CallType
import com.example.data.model.IncomingCallInvite
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * Receives high-priority data-only FCM wake messages when Mio is closed, killed,
 * or on a locked device, keeping all message plaintext off push payloads.
 */
class MioFirebaseMessagingService : FirebaseMessagingService() {

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  override fun onNewToken(token: String) {
    val cleanToken = token.trim().take(MAX_TOKEN_LENGTH)
    if (cleanToken.isBlank()) return
    val appCtx = applicationContext
    serviceScope.launch {
      runCatching {
        MioPreferences(appCtx).setPendingFcmToken(cleanToken)
      }
      val uid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
      if (!uid.isNullOrBlank()) {
        runCatching {
          val db = FirebaseFirestore.getInstance(appCtx.getString(R.string.firestore_database_id))
          db.collection("users").document(uid).update(
            mapOf(
              "fcmToken" to cleanToken,
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          ).await()
        }.onFailure { err ->
          Log.w(TAG, "Immediate FCM token sync skipped: ${err.javaClass.simpleName}")
        }
      }
    }
  }

  override fun onMessageReceived(remoteMessage: RemoteMessage) {
    handleDataPayload(remoteMessage.data)
  }

  internal fun handleDataPayload(data: Map<String, String>) {
    if (data.isEmpty()) return
    val type = data["type"].orEmpty()
    val appCtx = applicationContext
    MioNotificationHelper.ensureChannels(appCtx)

    when (type) {
      "ping" -> {
        MioNotificationHelper.showTestPushNotification(appCtx)
      }
      "incoming_call" -> {
        handleIncomingCallPush(data)
      }
      "call_ended" -> {
        handleCallEndedPush(data)
      }
      "new_message" -> {
        handleNewMessagePush(data)
      }
    }
  }

  private fun handleIncomingCallPush(data: Map<String, String>) {
    val callId = data["callId"].orEmpty()
    val chatId = data["chatId"].orEmpty()
    val callerId = data["callerId"].orEmpty()
    if (
      !MioConstants.SAFE_ID_REGEX.matches(callId) ||
      !MioConstants.SAFE_ID_REGEX.matches(chatId) ||
      !MioConstants.SAFE_ID_REGEX.matches(callerId)
    ) {
      return
    }
    val currentUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
    if (!currentUid.isNullOrBlank() && currentUid == callerId) return

    val createdAtMs = data["createdAtMs"]?.toLongOrNull() ?: System.currentTimeMillis()
    if (createdAtMs > 0L && (System.currentTimeMillis() - createdAtMs) > MioConstants.CALL_STALE_INVITE_MS) {
      return
    }

    val invite = IncomingCallInvite(
      callId = callId,
      chatId = chatId,
      callerId = callerId,
      callerName = data["callerName"].orEmpty().trim().take(60),
      callerUsername = data["callerUsername"].orEmpty().trim().take(32),
      type = CallType.fromWire(data["callType"]),
      status = CallStatus.RINGING,
      createdAtMs = createdAtMs,
      transport = if (data["transport"] == "firestore") CallTransport.FIRESTORE else CallTransport.RTDB,
    )

    val appCtx = applicationContext
    val manager = CallSessionHolder.activeManager
    if (manager != null && manager.activeCall.value != null) {
      // Already in an active call
      return
    }

    val settings = runCatching {
      kotlinx.coroutines.runBlocking { MioPreferences(appCtx).settings.first() }
    }.getOrNull()
    if (settings != null && (!settings.notificationsEnabled || !settings.callNotificationsEnabled)) {
      return
    }

    if (ActiveChatTracker.isAppForegrounded && manager != null) {
      manager.presentIncomingInviteFromPush(invite)
      return
    }

    MioNotificationHelper.showIncomingCallNotification(appCtx, invite)
  }

  private fun handleCallEndedPush(data: Map<String, String>) {
    val callId = data["callId"].orEmpty()
    val appCtx = applicationContext
    MioNotificationHelper.cancelIncomingCallNotification(appCtx)
    if (MioConstants.SAFE_ID_REGEX.matches(callId)) {
      CallSessionHolder.activeManager?.clearIncomingInviteIfMatches(callId)
    }
  }

  private fun handleNewMessagePush(data: Map<String, String>) {
    val chatId = data["chatId"].orEmpty()
    val senderUid = data["senderUid"].orEmpty()
    if (
      !MioConstants.SAFE_ID_REGEX.matches(chatId) ||
      !MioConstants.SAFE_ID_REGEX.matches(senderUid)
    ) {
      return
    }
    val currentUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
    if (!currentUid.isNullOrBlank() && currentUid == senderUid) return
    if (ActiveChatTracker.shouldSuppressMessageNotification(chatId)) return

    val appCtx = applicationContext
    val settings = runCatching {
      kotlinx.coroutines.runBlocking { MioPreferences(appCtx).settings.first() }
    }.getOrNull()
    if (settings != null && !settings.notificationsEnabled) {
      return
    }

    val senderName = data["senderName"].orEmpty().trim().take(60)
      .ifBlank { data["senderUsername"].orEmpty().trim().take(32) }
    val isMood = data["messageKind"] == "mood"
    val moodLabel = data["moodId"]?.let { CatMood.fromId(it)?.label }

    MioNotificationHelper.showIncomingMessageNotification(
      context = appCtx,
      chatId = chatId,
      senderName = senderName,
      isMood = isMood,
      moodLabel = moodLabel,
    )
  }

  override fun onDestroy() {
    serviceScope.cancel()
    super.onDestroy()
  }

  private companion object {
    const val TAG = "MioFcmService"
    const val MAX_TOKEN_LENGTH = 512
  }
}
