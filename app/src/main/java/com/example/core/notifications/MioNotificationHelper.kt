package com.example.core.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.core.calls.CallActionReceiver
import com.example.core.calls.MioCallForegroundService
import com.example.core.config.MioConstants
import com.example.core.config.MioCopy
import com.example.data.model.CallTransport
import com.example.data.model.CallType
import com.example.data.model.IncomingCallInvite

/**
 * Central Android Notification builder and channel manager for Mio:
 * - High-priority incoming call full-screen notifications (NotificationCompat.CallStyle)
 * - Persistent ongoing call notifications for locked screen & Recents survival
 * - Privacy-safe new message notifications (zero plaintext in FCM or lockscreen previews)
 */
object MioNotificationHelper {

  const val CHANNEL_MESSAGES = "mio_messages"
  const val CHANNEL_INCOMING_CALLS = "mio_incoming_calls"
  const val CHANNEL_ONGOING_CALLS = MioCallForegroundService.CHANNEL_ONGOING_CALLS
  const val CHANNEL_DIAGNOSTICS = "mio_diagnostics"

  const val INCOMING_CALL_NOTIFICATION_ID = 42001
  const val ONGOING_CALL_NOTIFICATION_ID = MioCallForegroundService.ONGOING_CALL_NOTIFICATION_ID
  const val TEST_PUSH_NOTIFICATION_ID = 42003
  private const val MESSAGE_NOTIFICATION_ID_BASE = 50_000

  const val ACTION_VIEW_INCOMING_CALL = "com.example.action.VIEW_INCOMING_CALL"
  const val ACTION_ANSWER_INCOMING_CALL = "com.example.action.ANSWER_INCOMING_CALL"
  const val ACTION_OPEN_CHAT = "com.example.action.OPEN_CHAT"

  const val EXTRA_OPEN_CHAT_ID = "open_chat_id"
  const val EXTRA_CALL_ID = "extra_notif_call_id"
  const val EXTRA_CALLER_ID = "extra_notif_caller_id"
  const val EXTRA_CALLER_NAME = "extra_notif_caller_name"
  const val EXTRA_CALLER_USERNAME = "extra_notif_caller_username"
  const val EXTRA_CALL_TYPE = "extra_notif_call_type"
  const val EXTRA_CALL_TRANSPORT = "extra_notif_call_transport"
  const val EXTRA_CALL_CREATED_AT_MS = "extra_notif_call_created_at_ms"

  @Volatile private var activeIncomingCallId: String? = null

  fun ensureChannels(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val appCtx = context.applicationContext
    val manager = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

    val messagesChannel = NotificationChannel(
      CHANNEL_MESSAGES,
      MioCopy.NOTIF_CHANNEL_MESSAGES,
      NotificationManager.IMPORTANCE_HIGH,
    ).apply {
      enableVibration(true)
      lockscreenVisibility = Notification.VISIBILITY_PRIVATE
    }

    val ringtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
    val ringtoneAttributes = AudioAttributes.Builder()
      .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
      .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
      .build()

    val incomingCallsChannel = NotificationChannel(
      CHANNEL_INCOMING_CALLS,
      MioCopy.NOTIF_CHANNEL_CALLS,
      NotificationManager.IMPORTANCE_HIGH,
    ).apply {
      setSound(ringtoneUri, ringtoneAttributes)
      enableVibration(true)
      vibrationPattern = longArrayOf(0L, 650L, 450L, 650L)
      lockscreenVisibility = Notification.VISIBILITY_PUBLIC
    }

    val ongoingCallsChannel = NotificationChannel(
      CHANNEL_ONGOING_CALLS,
      MioCopy.NOTIF_CHANNEL_ONGOING,
      NotificationManager.IMPORTANCE_LOW,
    ).apply {
      setSound(null, null)
      enableVibration(false)
      lockscreenVisibility = Notification.VISIBILITY_PUBLIC
    }

    val diagnosticsChannel = NotificationChannel(
      CHANNEL_DIAGNOSTICS,
      MioCopy.NOTIF_CHANNEL_DIAGNOSTICS,
      NotificationManager.IMPORTANCE_DEFAULT,
    )

    manager.createNotificationChannels(
      listOf(messagesChannel, incomingCallsChannel, ongoingCallsChannel, diagnosticsChannel),
    )
  }

  fun canPostNotifications(context: Context): Boolean {
    val appCtx = context.applicationContext
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      val granted = ContextCompat.checkSelfPermission(
        appCtx,
        Manifest.permission.POST_NOTIFICATIONS,
      ) == PackageManager.PERMISSION_GRANTED
      if (!granted) return false
    }
    return NotificationManagerCompat.from(appCtx).areNotificationsEnabled()
  }

  fun canUseFullScreenIntent(context: Context): Boolean {
    val appCtx = context.applicationContext
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return true
    val manager = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return true
    return manager.canUseFullScreenIntent()
  }

  fun buildOngoingCallNotification(
    context: Context,
    peerName: String,
    statusLabel: String,
    isConnected: Boolean,
    connectedAtMs: Long,
  ): Notification {
    val appCtx = context.applicationContext
    ensureChannels(appCtx)

    val safeName = peerName.ifBlank { MioCopy.APP_NAME }
    val callerPerson = Person.Builder()
      .setName(safeName)
      .setImportant(true)
      .build()

    val openIntent = Intent(appCtx, MainActivity::class.java).apply {
      action = MioCallForegroundService.ACTION_OPEN_ACTIVE_CALL
      flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
    }
    val openPending = PendingIntent.getActivity(
      appCtx,
      ONGOING_CALL_NOTIFICATION_ID,
      openIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val hangUpPending = PendingIntent.getBroadcast(
      appCtx,
      ONGOING_CALL_NOTIFICATION_ID + 10,
      CallActionReceiver.hangUpIntent(appCtx),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val builder = NotificationCompat.Builder(appCtx, CHANNEL_ONGOING_CALLS)
      .setSmallIcon(R.drawable.ic_notification_mio)
      .setContentTitle(safeName)
      .setContentText(statusLabel)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setSilent(true)
      .setCategory(NotificationCompat.CATEGORY_CALL)
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
      .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
      .setStyle(NotificationCompat.CallStyle.forOngoingCall(callerPerson, hangUpPending))
      .setContentIntent(openPending)

    if (isConnected && connectedAtMs > 0L) {
      builder.setUsesChronometer(true)
      builder.setWhen(connectedAtMs)
    }
    return builder.build()
  }

  @SuppressLint("MissingPermission")
  fun showIncomingCallNotification(context: Context, invite: IncomingCallInvite): Boolean {
    val appCtx = context.applicationContext
    ensureChannels(appCtx)
    if (!canPostNotifications(appCtx)) return false
    if (activeIncomingCallId == invite.callId) return true

    val safeName = invite.callerName.ifBlank {
      invite.callerUsername.ifBlank { MioCopy.APP_NAME }
    }
    val callerPerson = Person.Builder()
      .setName(safeName)
      .setImportant(true)
      .build()

    val viewIntent = Intent(appCtx, MainActivity::class.java).apply {
      action = ACTION_VIEW_INCOMING_CALL
      flags = Intent.FLAG_ACTIVITY_NEW_TASK or
        Intent.FLAG_ACTIVITY_SINGLE_TOP or
        Intent.FLAG_ACTIVITY_CLEAR_TOP
      putIncomingCallExtras(this, invite)
    }
    val viewPending = PendingIntent.getActivity(
      appCtx,
      INCOMING_CALL_NOTIFICATION_ID,
      viewIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val answerIntent = Intent(appCtx, MainActivity::class.java).apply {
      action = ACTION_ANSWER_INCOMING_CALL
      flags = Intent.FLAG_ACTIVITY_NEW_TASK or
        Intent.FLAG_ACTIVITY_SINGLE_TOP or
        Intent.FLAG_ACTIVITY_CLEAR_TOP
      putIncomingCallExtras(this, invite)
    }
    val answerPending = PendingIntent.getActivity(
      appCtx,
      INCOMING_CALL_NOTIFICATION_ID + 1,
      answerIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val declinePending = PendingIntent.getBroadcast(
      appCtx,
      INCOMING_CALL_NOTIFICATION_ID + 2,
      CallActionReceiver.declineIntent(appCtx, invite),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val callTypeText = if (invite.type == CallType.VIDEO) {
      MioCopy.CALL_INCOMING_VIDEO
    } else {
      MioCopy.CALL_INCOMING_VOICE
    }

    val notification = NotificationCompat.Builder(appCtx, CHANNEL_INCOMING_CALLS)
      .setSmallIcon(R.drawable.ic_notification_mio)
      .setContentTitle(safeName)
      .setContentText(callTypeText)
      .setPriority(NotificationCompat.PRIORITY_MAX)
      .setCategory(NotificationCompat.CATEGORY_CALL)
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
      .setOngoing(true)
      .setAutoCancel(false)
      .setTimeoutAfter(MioConstants.CALL_RING_TIMEOUT_MS)
      .setStyle(NotificationCompat.CallStyle.forIncomingCall(callerPerson, declinePending, answerPending))
      .setContentIntent(viewPending)
      .setFullScreenIntent(viewPending, canUseFullScreenIntent(appCtx))
      .build()
      .apply {
        flags = flags or Notification.FLAG_INSISTENT
      }

    return runCatching {
      NotificationManagerCompat.from(appCtx).notify(INCOMING_CALL_NOTIFICATION_ID, notification)
      activeIncomingCallId = invite.callId
      true
    }.getOrDefault(false)
  }

  fun cancelIncomingCallNotification(context: Context) {
    activeIncomingCallId = null
    runCatching {
      NotificationManagerCompat.from(context.applicationContext)
        .cancel(INCOMING_CALL_NOTIFICATION_ID)
    }
  }

  @SuppressLint("MissingPermission")
  fun showIncomingMessageNotification(
    context: Context,
    chatId: String,
    senderName: String,
    isMood: Boolean,
    moodLabel: String?,
    isVoice: Boolean = false,
  ) {
    val appCtx = context.applicationContext
    ensureChannels(appCtx)
    if (!canPostNotifications(appCtx)) return
    if (!MioConstants.SAFE_ID_REGEX.matches(chatId)) return

    val safeSender = senderName.trim().ifBlank { MioCopy.APP_NAME }
    val body = when {
      isVoice -> MioCopy.NOTIF_NEW_VOICE_TEXT
      isMood -> {
        val label = moodLabel?.trim().orEmpty()
        if (label.isNotEmpty()) "${MioCopy.NOTIF_NEW_MOOD_TEXT} ($label)" else MioCopy.NOTIF_NEW_MOOD_TEXT
      }
      else -> MioCopy.NOTIF_NEW_MESSAGE_TEXT
    }

    val notificationId = MESSAGE_NOTIFICATION_ID_BASE + (chatId.hashCode() and 0x0FFF)
    val openIntent = Intent(appCtx, MainActivity::class.java).apply {
      action = ACTION_OPEN_CHAT
      flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
      putExtra(EXTRA_OPEN_CHAT_ID, chatId)
    }
    val openPending = PendingIntent.getActivity(
      appCtx,
      notificationId,
      openIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val notification = NotificationCompat.Builder(appCtx, CHANNEL_MESSAGES)
      .setSmallIcon(R.drawable.ic_notification_mio)
      .setContentTitle(safeSender)
      .setContentText(body)
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setCategory(NotificationCompat.CATEGORY_MESSAGE)
      .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
      .setAutoCancel(true)
      .setContentIntent(openPending)
      .build()

    runCatching {
      NotificationManagerCompat.from(appCtx).notify(notificationId, notification)
    }
  }

  fun cancelMessageNotification(context: Context, chatId: String) {
    if (!MioConstants.SAFE_ID_REGEX.matches(chatId)) return
    val notificationId = MESSAGE_NOTIFICATION_ID_BASE + (chatId.hashCode() and 0x0FFF)
    runCatching {
      NotificationManagerCompat.from(context.applicationContext).cancel(notificationId)
    }
  }

  @SuppressLint("MissingPermission")
  fun showTestPushNotification(context: Context) {
    val appCtx = context.applicationContext
    ensureChannels(appCtx)
    if (!canPostNotifications(appCtx)) return

    val openIntent = Intent(appCtx, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
    }
    val openPending = PendingIntent.getActivity(
      appCtx,
      TEST_PUSH_NOTIFICATION_ID,
      openIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val notification = NotificationCompat.Builder(appCtx, CHANNEL_DIAGNOSTICS)
      .setSmallIcon(R.drawable.ic_notification_mio)
      .setContentTitle(MioCopy.NOTIF_TEST_TITLE)
      .setContentText(MioCopy.NOTIF_TEST_BODY)
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setAutoCancel(true)
      .setContentIntent(openPending)
      .build()

    runCatching {
      NotificationManagerCompat.from(appCtx).notify(TEST_PUSH_NOTIFICATION_ID, notification)
    }
  }

  fun putIncomingCallExtras(intent: Intent, invite: IncomingCallInvite) {
    intent.putExtra(EXTRA_CALL_ID, invite.callId)
    intent.putExtra(EXTRA_OPEN_CHAT_ID, invite.chatId)
    intent.putExtra(EXTRA_CALLER_ID, invite.callerId)
    intent.putExtra(EXTRA_CALLER_NAME, invite.callerName)
    intent.putExtra(EXTRA_CALLER_USERNAME, invite.callerUsername)
    intent.putExtra(EXTRA_CALL_TYPE, invite.type.wire)
    intent.putExtra(
      EXTRA_CALL_TRANSPORT,
      if (invite.transport == CallTransport.FIRESTORE) "firestore" else "rtdb",
    )
    intent.putExtra(EXTRA_CALL_CREATED_AT_MS, invite.createdAtMs)
  }

  fun parseIncomingCallInvite(intent: Intent?): IncomingCallInvite? {
    if (intent == null) return null
    val callId = intent.getStringExtra(EXTRA_CALL_ID).orEmpty()
    val chatId = intent.getStringExtra(EXTRA_OPEN_CHAT_ID).orEmpty()
    val callerId = intent.getStringExtra(EXTRA_CALLER_ID).orEmpty()
    if (
      !MioConstants.SAFE_ID_REGEX.matches(callId) ||
      !MioConstants.SAFE_ID_REGEX.matches(chatId) ||
      !MioConstants.SAFE_ID_REGEX.matches(callerId)
    ) {
      return null
    }
    val transportStr = intent.getStringExtra(EXTRA_CALL_TRANSPORT).orEmpty().lowercase()
    return IncomingCallInvite(
      callId = callId,
      chatId = chatId,
      callerId = callerId,
      callerName = intent.getStringExtra(EXTRA_CALLER_NAME).orEmpty().ifBlank { MioCopy.APP_NAME },
      callerUsername = intent.getStringExtra(EXTRA_CALLER_USERNAME).orEmpty(),
      type = CallType.fromWire(intent.getStringExtra(EXTRA_CALL_TYPE)),
      status = com.example.data.model.CallStatus.RINGING,
      createdAtMs = intent.getLongExtra(EXTRA_CALL_CREATED_AT_MS, System.currentTimeMillis()),
      transport = if (transportStr == "firestore") CallTransport.FIRESTORE else CallTransport.RTDB,
    )
  }
}
