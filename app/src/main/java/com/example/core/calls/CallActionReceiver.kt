package com.example.core.calls

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.R
import com.example.core.config.MioConstants
import com.example.core.notifications.MioNotificationHelper
import com.example.core.notifications.OkHttpPushNotificationRelay
import com.example.data.model.CallStatus
import com.example.data.model.CallTransport
import com.example.data.model.IncomingCallInvite
import com.example.data.remote.RtdbCallSignalingRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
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
        CallSessionHolder.activeManager?.endCall(CallStatus.ENDED)
        MioNotificationHelper.cancelIncomingCallNotification(appContext)
        MioCallForegroundService.stop(appContext)
      }
      ACTION_DECLINE_CALL -> {
        MioNotificationHelper.cancelIncomingCallNotification(appContext)
        val invite = MioNotificationHelper.parseIncomingCallInvite(intent) ?: return
        val uid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull().orEmpty()
        val manager = CallSessionHolder.activeManager
        if (manager != null && uid.isNotBlank()) {
          manager.declineCall(invite, uid)
          return
        }
        if (!MioConstants.SAFE_ID_REGEX.matches(uid)) return

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
          try {
            val repo = RtdbCallSignalingRepository(
              firestoreProvider = {
                FirebaseFirestore.getInstance(appContext.getString(R.string.firestore_database_id))
              },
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
          } finally {
            pendingResult.finish()
          }
        }
      }
    }
  }

  companion object {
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
