package com.example.core.notifications

import android.util.Log
import com.example.R
import com.example.core.calls.CallSessionHolder
import com.example.core.config.CatMood
import com.example.core.config.FirebaseAppGuard
import com.example.core.config.MioConstants
import com.example.core.crypto.EcdhAesCryptoService
import com.example.data.local.MioDatabase
import com.example.data.local.MioPreferences
import com.example.data.model.CallSignalKind
import com.example.data.model.CallStatus
import com.example.data.model.CallTransport
import com.example.data.model.CallType
import com.example.data.model.IncomingCallInvite
import com.example.data.model.IncomingCallSignalPush
import com.example.data.remote.FirebaseChatRepository
import com.example.data.remote.RtdbCallSignalingRepository
import com.google.firebase.firestore.FieldValue
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Receives high-priority data-only FCM wake messages when Mio is closed, killed,
 * or on a locked device, keeping all message plaintext off push payloads.
 */
class MioFirebaseMessagingService : FirebaseMessagingService() {

  private val scopeExceptionHandler = CoroutineExceptionHandler { _, throwable ->
    Log.w(TAG, "Background push task failed safely: ${throwable.javaClass.simpleName}")
  }
  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + scopeExceptionHandler)

  override fun onNewToken(token: String) {
    val cleanToken = token.trim().take(MAX_TOKEN_LENGTH)
    if (cleanToken.isBlank()) return
    val appCtx = applicationContext
    serviceScope.launch {
      runCatching {
        MioPreferences(appCtx).setPendingFcmToken(cleanToken)
      }
      val uid = FirebaseAppGuard.safeAuthOrNull(appCtx)?.currentUser?.uid
      if (!uid.isNullOrBlank()) {
        runCatching {
          val db = FirebaseAppGuard.safeFirestoreOrNull(appCtx) ?: return@runCatching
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
      "call_signal" -> {
        handleCallSignalPush(data)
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
    val appCtx = applicationContext
    val currentUid = FirebaseAppGuard.safeAuthOrNull(appCtx)?.currentUser?.uid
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

    val manager = CallSessionHolder.activeManager
    if (manager != null && manager.activeCall.value != null) {
      // Already in an active call
      return
    }

    val prefs = MioPreferences(appCtx)
    val settings = runCatching {
      kotlinx.coroutines.runBlocking { prefs.settings.first() }
    }.getOrNull()
    if (settings != null && (!settings.notificationsEnabled || !settings.callNotificationsEnabled)) {
      return
    }
    if (!currentUid.isNullOrBlank()) {
      val callsMutedUntil = runCatching {
        runBlocking { prefs.observeMutedCallsMap(currentUid).first()[chatId] ?: 0L }
      }.getOrDefault(0L)
      val nowMs = System.currentTimeMillis()
      if (callsMutedUntil == Long.MAX_VALUE || callsMutedUntil > nowMs) {
        return
      }
    }

    if (ActiveChatTracker.isAppForegrounded && manager != null) {
      manager.presentIncomingInviteFromPush(invite)
      return
    }

    val shown = MioNotificationHelper.showIncomingCallNotification(appCtx, invite)
    if (shown && !currentUid.isNullOrBlank()) {
      runCatching {
        runBlocking(Dispatchers.IO) {
          withTimeoutOrNull(CALL_RING_ACK_TIMEOUT_MS) {
            val db = FirebaseAppGuard.safeFirestoreOrNull(appCtx) ?: return@withTimeoutOrNull
            val repo = RtdbCallSignalingRepository(
              firestoreProvider = { db },
            )
            repo.registerIncomingCallContext(invite.callId, invite.chatId, invite.transport)
            repo.acknowledgeRinging(invite.callId, currentUid)
          }
        }
      }.onFailure { err ->
        Log.w(TAG, "Background call ring ack skipped: ${err.javaClass.simpleName}")
      }
      manager?.acknowledgeIncomingInviteRinging(invite, currentUid)
    }
  }

  private fun handleCallEndedPush(data: Map<String, String>) {
    val callId = data["callId"].orEmpty()
    val appCtx = applicationContext
    MioNotificationHelper.cancelIncomingCallNotification(appCtx)
    if (MioConstants.SAFE_ID_REGEX.matches(callId)) {
      CallSessionHolder.activeManager?.clearIncomingInviteIfMatches(callId)
    }
  }

  private fun handleCallSignalPush(data: Map<String, String>) {
    val callId = data["callId"].orEmpty()
    val chatId = data["chatId"].orEmpty()
    val senderUid = data["senderUid"].orEmpty()
    val signalKind = CallSignalKind.fromWire(data["signalKind"]) ?: return
    if (
      !MioConstants.SAFE_ID_REGEX.matches(callId) ||
      !MioConstants.SAFE_ID_REGEX.matches(chatId) ||
      !MioConstants.SAFE_ID_REGEX.matches(senderUid)
    ) {
      return
    }
    val currentUid = FirebaseAppGuard.safeAuthOrNull(applicationContext)?.currentUser?.uid
    if (!currentUid.isNullOrBlank() && currentUid == senderUid) return

    val push = IncomingCallSignalPush(
      callId = callId,
      sessionId = data["sessionId"].orEmpty().take(128),
      chatId = chatId,
      senderUid = senderUid,
      signalKind = signalKind,
      sdpType = data["sdpType"].orEmpty().take(16),
      sdp = data["sdp"].orEmpty().take(4096),
      sdpOmitted = data["sdpOmitted"] == "1",
      sdpMid = data["sdpMid"].orEmpty().take(64),
      sdpMLineIndex = data["sdpMLineIndex"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
      candidate = data["candidate"].orEmpty().take(2048),
      callStatus = data["callStatus"]?.takeIf { it.isNotBlank() }?.let { CallStatus.fromWire(it) },
      transport = if (data["transport"] == "firestore") CallTransport.FIRESTORE else CallTransport.RTDB,
      seq = data["seq"]?.toLongOrNull() ?: 0L,
    )
    CallSessionHolder.activeManager?.onIncomingCallSignalPush(push)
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
    val appCtx = applicationContext
    val currentUid = FirebaseAppGuard.safeAuthOrNull(appCtx)?.currentUser?.uid
    if (!currentUid.isNullOrBlank() && currentUid == senderUid) return

    // Acknowledge delivery even while the app is killed/backgrounded (and even if notifications are muted),
    // without touching RTDB presence so the user is never falsely marked Active.
    if (!currentUid.isNullOrBlank()) {
      runCatching {
        runBlocking(Dispatchers.IO) {
          withTimeoutOrNull(DELIVERY_ACK_TIMEOUT_MS) {
            val db = FirebaseAppGuard.safeFirestoreOrNull(appCtx) ?: return@withTimeoutOrNull
            val chatSnap = db.collection("chats").document(chatId).get().await()
            if (!chatSnap.exists()) return@withTimeoutOrNull
            val status = chatSnap.getString("status")
            val blockedBy = (chatSnap.get("blockedBy") as? List<*>).orEmpty()
            val participants = (chatSnap.get("participantUids") as? List<*>)
              ?.filterIsInstance<String>()
              .orEmpty()
            if (status != "accepted" || blockedBy.isNotEmpty() || currentUid !in participants) {
              return@withTimeoutOrNull
            }
            val pubKeys = (chatSnap.get("participantPublicKeys") as? Map<*, *>)
              ?.entries
              ?.mapNotNull { (k, v) -> if (k is String && v is String) k to v else null }
              ?.toMap()
              .orEmpty()
            val partnerPublicKey = pubKeys[senderUid].orEmpty()
            val prefs = MioPreferences(appCtx)
            val chatRepo = FirebaseChatRepository(
              db = db,
              cryptoService = EcdhAesCryptoService(appCtx),
              localMessageDao = MioDatabase.getInstance(appCtx).localMessageDao(),
              settingsStore = prefs,
              filesDir = appCtx.filesDir,
            )
            chatRepo.acknowledgeIncomingDelivery(
              chatId = chatId,
              myUid = currentUid,
              partnerPublicKey = partnerPublicKey,
            )
          }
        }
      }.onFailure { err ->
        Log.w(TAG, "Background delivery ack skipped: ${err.javaClass.simpleName}")
      }
    }

    if (ActiveChatTracker.shouldSuppressMessageNotification(chatId)) return

    val prefs = MioPreferences(appCtx)
    val settings = runCatching {
      runBlocking { prefs.settings.first() }
    }.getOrNull()
    if (settings != null && !settings.notificationsEnabled) {
      return
    }
    if (!currentUid.isNullOrBlank()) {
      val messagesMutedUntil = runCatching {
        runBlocking { prefs.observeMutedMessagesMap(currentUid).first()[chatId] ?: 0L }
      }.getOrDefault(0L)
      val nowMs = System.currentTimeMillis()
      if (messagesMutedUntil == Long.MAX_VALUE || messagesMutedUntil > nowMs) {
        return
      }
    }

    val senderName = data["senderName"].orEmpty().trim().take(60)
      .ifBlank { data["senderUsername"].orEmpty().trim().take(32) }
    val messageKind = data["messageKind"]
    val isMood = messageKind == "mood"
    val isVoice = messageKind == "voice"
    val moodLabel = data["moodId"]?.let { CatMood.fromId(it)?.label }

    MioNotificationHelper.showIncomingMessageNotification(
      context = appCtx,
      chatId = chatId,
      senderName = senderName,
      isMood = isMood,
      moodLabel = moodLabel,
      isVoice = isVoice,
    )
  }

  override fun onDestroy() {
    serviceScope.cancel()
    super.onDestroy()
  }

  private companion object {
    const val TAG = "MioFcmService"
    const val MAX_TOKEN_LENGTH = 512
    const val CALL_RING_ACK_TIMEOUT_MS = 5_000L
    const val DELIVERY_ACK_TIMEOUT_MS = 8_000L
  }
}
