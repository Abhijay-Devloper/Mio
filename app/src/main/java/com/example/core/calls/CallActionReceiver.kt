package com.example.core.calls

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.core.config.FirebaseAppGuard
import com.example.core.config.MioConstants
import com.example.core.notifications.MioNotificationHelper
import com.example.core.notifications.OkHttpPushNotificationRelay
import com.example.data.model.CallStatus
import com.example.data.model.IncomingCallInvite
import com.example.data.remote.RtdbCallSignalingRepository
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Handles CallStyle notification action buttons:
 * - Hanging up an ongoing call (from locked screen or after Recents swipe)
 * - Declining an incoming call even when Mio was killed before opening MainActivity
 */
class CallActionReceiver : BroadcastReceiver() {

  override fun onReceive(context: Context, intent: Intent) {
    val appContext = context.applicationContext
    when (intent.action) {
      ACTION_HANGUP_CALL -> {
        runCatching { CallSessionHolder.activeManager?.endCall(CallStatus.ENDED) }
        MioNotificationHelper.cancelIncomingCallNotification(appContext)
        MioCallForegroundService.stop(appContext)
      }
      ACTION_DECLINE_CALL -> {
        MioNotificationHelper.cancelIncomingCallNotification(appContext)
        val invite = MioNotificationHelper.parseIncomingCallInvite(intent) ?: return
        val auth = FirebaseAppGuard.safeAuthOrNull(appContext) ?: return
        val uid = runCatching { auth.currentUser?.uid }.getOrNull().orEmpty()
        val manager = CallSessionHolder.activeManager
        if (manager != null && uid.isNotBlank()) {
          manager.declineCall(invite, uid)
          return
        }
        if (!MioConstants.SAFE_ID_REGEX.matches(uid)) return
        val firestore = FirebaseAppGuard.safeFirestoreOrNull(appContext) ?: return

        val pendingResult = goAsync()
        val handler = CoroutineExceptionHandler { _, err ->
          Log.w(TAG, "Decline broadcast background task failed: ${err.javaClass.simpleName}")
        }
        CoroutineScope(SupervisorJob() + Dispatchers.IO + handler).launch {
          try {
            val repo = RtdbCallSignalingRepository(
              firestoreProvider = { firestore },
            )
            repo.registerIncomingCallContext(invite.callId, invite.chatId, invite.transport)
            repo.updateCallStatus(invite.callId, uid, CallStatus.DECLINED)
            repo.removeIncomingInvite(uid, invite.callId)
            OkHttpPushNotificationRelay().notifyCallEnded(
              callId = invite.callId,
              chatId = invite.chatId,
              recipientUid = invite.callerId,
              reason = CallStatus.DECLINED,
            )
          } catch (t: Throwable) {
            Log.w(TAG, "Decline broadcast action skipped: ${t.javaClass.simpleName}")
          } finally {
            runCatching { pendingResult.finish() }
          }
        }
      }
    }
  }

  companion object {
    private const val TAG = "CallActionReceiver"
    const val ACTION_HANGUP_CALL = "com.example.action.CALL_HANGUP"
    const val ACTION_DECLINE_CALL = "com.example.action.CALL_DECLINE"

    fun hangUpIntent(context: Context): Intent {
      return Intent(context.applicationContext, CallActionReceiver::class.java).apply {
        action = ACTION_HANGUP_CALL
      }
    }

    fun declineIntent(context: Context, invite: IncomingCallInvite): Intent {
      return Intent(context.applicationContext, CallActionReceiver::class.java).apply {
        action = ACTION_DECLINE_CALL
        MioNotificationHelper.putIncomingCallExtras(this, invite)
      }
    }
  }
}
