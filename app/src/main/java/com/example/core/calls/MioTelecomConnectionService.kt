package com.example.core.calls

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.telecom.CallAudioState
import android.telecom.Connection
import android.telecom.ConnectionRequest
import android.telecom.ConnectionService
import android.telecom.DisconnectCause
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.util.Log
import androidx.annotation.RequiresApi
import com.example.core.config.MioCopy
import com.example.data.model.CallStatus
import java.util.concurrent.ConcurrentHashMap

/**
 * Self-managed Android Telecom ConnectionService so Android's system_server holds an
 * active VoIP call binding while a Mio voice/video call is running. This elevates process
 * importance and preserves background microphone access if the user swipes Mio from Recents.
 */
@RequiresApi(Build.VERSION_CODES.O)
class MioTelecomConnectionService : ConnectionService() {

  override fun onCreateOutgoingConnection(
    connectionManagerPhoneAccount: PhoneAccountHandle?,
    request: ConnectionRequest?,
  ): Connection {
    val callId = request?.extras?.getString(TelecomCallBridge.EXTRA_CALL_ID).orEmpty()
    val peerName = request?.extras?.getString(TelecomCallBridge.EXTRA_PEER_NAME).orEmpty()
      .ifBlank { MioCopy.APP_NAME }
    val isVideo = request?.extras?.getBoolean(TelecomCallBridge.EXTRA_IS_VIDEO, false) ?: false
    val connection = MioTelecomConnection(callId, isVideo).apply {
      setConnectionProperties(Connection.PROPERTY_SELF_MANAGED)
      setAudioModeIsVoip(true)
      setCallerDisplayName(peerName, TelecomManager.PRESENTATION_ALLOWED)
      setAddress(
        request?.address ?: Uri.fromParts(TelecomCallBridge.SCHEME_MIO, peerName, null),
        TelecomManager.PRESENTATION_ALLOWED,
      )
      setDialing()
    }
    TelecomCallBridge.registerConnection(callId, connection)
    if (isVideo) {
      @Suppress("DEPRECATION")
      runCatching { connection.setAudioRoute(CallAudioState.ROUTE_SPEAKER) }
    }
    return connection
  }

  override fun onCreateIncomingConnection(
    connectionManagerPhoneAccount: PhoneAccountHandle?,
    request: ConnectionRequest?,
  ): Connection {
    val callId = request?.extras?.getString(TelecomCallBridge.EXTRA_CALL_ID).orEmpty()
    val peerName = request?.extras?.getString(TelecomCallBridge.EXTRA_PEER_NAME).orEmpty()
      .ifBlank { MioCopy.APP_NAME }
    val isVideo = request?.extras?.getBoolean(TelecomCallBridge.EXTRA_IS_VIDEO, false) ?: false
    val connection = MioTelecomConnection(callId, isVideo).apply {
      setConnectionProperties(Connection.PROPERTY_SELF_MANAGED)
      setAudioModeIsVoip(true)
      setCallerDisplayName(peerName, TelecomManager.PRESENTATION_ALLOWED)
      setAddress(
        request?.address ?: Uri.fromParts(TelecomCallBridge.SCHEME_MIO, peerName, null),
        TelecomManager.PRESENTATION_ALLOWED,
      )
      setActive()
    }
    TelecomCallBridge.registerConnection(callId, connection)
    if (isVideo) {
      @Suppress("DEPRECATION")
      runCatching { connection.setAudioRoute(CallAudioState.ROUTE_SPEAKER) }
    }
    return connection
  }

  override fun onCreateOutgoingConnectionFailed(
    connectionManagerPhoneAccount: PhoneAccountHandle?,
    request: ConnectionRequest?,
  ) {
    Log.w(TAG, "Self-managed outgoing Telecom connection skipped by system")
  }

  override fun onCreateIncomingConnectionFailed(
    connectionManagerPhoneAccount: PhoneAccountHandle?,
    request: ConnectionRequest?,
  ) {
    Log.w(TAG, "Self-managed incoming Telecom connection skipped by system")
  }

  private class MioTelecomConnection(
    private val callId: String,
    private val isVideo: Boolean,
  ) : Connection() {
    override fun onAnswer() {
      setActive()
      if (isVideo) {
        @Suppress("DEPRECATION")
        runCatching { setAudioRoute(CallAudioState.ROUTE_SPEAKER) }
      }
    }

    override fun onReject() {
      setDisconnected(DisconnectCause(DisconnectCause.REJECTED))
      destroy()
      TelecomCallBridge.unregisterConnection(callId, this)
    }

    override fun onAbort() {
      setDisconnected(DisconnectCause(DisconnectCause.CANCELED))
      destroy()
      TelecomCallBridge.unregisterConnection(callId, this)
      CallSessionHolder.activeManager?.endCall(CallStatus.ENDED)
    }

    override fun onDisconnect() {
      setDisconnected(DisconnectCause(DisconnectCause.LOCAL))
      destroy()
      TelecomCallBridge.unregisterConnection(callId, this)
      CallSessionHolder.activeManager?.endCall(CallStatus.ENDED)
    }
  }

  private companion object {
    const val TAG = "MioTelecomSvc"
  }
}

object TelecomCallBridge {
  const val EXTRA_CALL_ID = "mio_telecom_call_id"
  const val EXTRA_PEER_NAME = "mio_telecom_peer_name"
  const val EXTRA_IS_VIDEO = "mio_telecom_is_video"
  const val SCHEME_MIO = "mio"
  private const val ACCOUNT_ID = "mio_self_managed_calls"
  private const val TAG = "MioTelecom"

  private val activeConnections = ConcurrentHashMap<String, Connection>()

  fun ensurePhoneAccountRegistered(context: Context): PhoneAccountHandle? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
    val appCtx = context.applicationContext
    if (!appCtx.packageManager.hasSystemFeature(PackageManager.FEATURE_TELECOM)) return null
    val tm = appCtx.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager ?: return null

    return runCatching {
      val handle = PhoneAccountHandle(
        ComponentName(appCtx, MioTelecomConnectionService::class.java),
        ACCOUNT_ID,
      )
      val account = PhoneAccount.builder(handle, MioCopy.APP_NAME)
        .setCapabilities(PhoneAccount.CAPABILITY_SELF_MANAGED)
        .addSupportedUriScheme(SCHEME_MIO)
        .build()
      tm.registerPhoneAccount(account)
      handle
    }.onFailure { err ->
      Log.w(TAG, "PhoneAccount registration skipped: ${err.javaClass.simpleName}")
    }.getOrNull()
  }

  fun startOutgoingCall(context: Context, callId: String, peerName: String, isVideo: Boolean) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || callId.isBlank()) return
    val appCtx = context.applicationContext
    val tm = appCtx.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager ?: return
    val handle = ensurePhoneAccountRegistered(appCtx) ?: return
    runCatching {
      val extras = Bundle().apply {
        putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, handle)
        putBoolean(TelecomManager.EXTRA_START_CALL_WITH_SPEAKERPHONE, isVideo)
        putBundle(
          TelecomManager.EXTRA_OUTGOING_CALL_EXTRAS,
          Bundle().apply {
            putString(EXTRA_CALL_ID, callId)
            putString(EXTRA_PEER_NAME, peerName)
            putBoolean(EXTRA_IS_VIDEO, isVideo)
          },
        )
      }
      val uri = Uri.fromParts(SCHEME_MIO, peerName.ifBlank { MioCopy.APP_NAME }, null)
      @Suppress("MissingPermission")
      tm.placeCall(uri, extras)
    }.onFailure { err ->
      Log.w(TAG, "placeCall fallback to FGS only: ${err.javaClass.simpleName}")
    }
  }

  fun reportIncomingCall(
    context: Context,
    callId: String,
    peerName: String,
    isVideo: Boolean = false,
  ) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || callId.isBlank()) return
    val appCtx = context.applicationContext
    val tm = appCtx.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager ?: return
    val handle = ensurePhoneAccountRegistered(appCtx) ?: return
    runCatching {
      val extras = Bundle().apply {
        putString(EXTRA_CALL_ID, callId)
        putString(EXTRA_PEER_NAME, peerName)
        putBoolean(EXTRA_IS_VIDEO, isVideo)
      }
      tm.addNewIncomingCall(handle, extras)
    }.onFailure { err ->
      Log.w(TAG, "addNewIncomingCall fallback to FGS only: ${err.javaClass.simpleName}")
    }
  }

  fun setAudioRoute(callId: String?, route: com.example.data.model.CallAudioRoute) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || callId.isNullOrBlank()) return
    val conn = activeConnections[callId] ?: return
    runCatching {
      val telecomRoute = when (route) {
        com.example.data.model.CallAudioRoute.BLUETOOTH -> CallAudioState.ROUTE_BLUETOOTH
        com.example.data.model.CallAudioRoute.SPEAKER -> CallAudioState.ROUTE_SPEAKER
        com.example.data.model.CallAudioRoute.EARPIECE -> CallAudioState.ROUTE_WIRED_OR_EARPIECE
      }
      @Suppress("DEPRECATION")
      conn.setAudioRoute(telecomRoute)
    }
  }

  fun setSpeakerphone(callId: String?, speakerOn: Boolean) {
    setAudioRoute(
      callId = callId,
      route = if (speakerOn) {
        com.example.data.model.CallAudioRoute.SPEAKER
      } else {
        com.example.data.model.CallAudioRoute.EARPIECE
      },
    )
  }

  fun markCallActive(callId: String, isVideo: Boolean = false) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || callId.isBlank()) return
    runCatching {
      val conn = activeConnections[callId] ?: return
      conn.setActive()
      if (isVideo) {
        @Suppress("DEPRECATION")
        conn.setAudioRoute(CallAudioState.ROUTE_SPEAKER)
      }
    }
  }

  fun endCall(callId: String?) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || callId.isNullOrBlank()) return
    val conn = activeConnections.remove(callId) ?: return
    runCatching {
      conn.setDisconnected(DisconnectCause(DisconnectCause.LOCAL))
      conn.destroy()
    }
  }

  internal fun registerConnection(callId: String, connection: Connection) {
    if (callId.isNotBlank()) {
      activeConnections[callId] = connection
    }
  }

  internal fun unregisterConnection(callId: String, connection: Connection) {
    if (callId.isNotBlank()) {
      activeConnections.remove(callId, connection)
    }
  }
}
