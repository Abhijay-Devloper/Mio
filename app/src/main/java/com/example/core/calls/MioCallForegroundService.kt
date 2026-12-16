package com.example.core.calls

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.core.config.MioCopy
import com.example.core.notifications.MioNotificationHelper
import com.example.data.model.CallStatus
import com.example.data.model.CallType
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Keeps voice and video WebRTC calls alive all night when the user navigates away,
 * switches to other apps, locks the screen, or swipes Mio from Recents — combining
 * phoneCall|microphone foreground service types with continuous WakeLock/WifiLock
 * renewal and network-change recovery.
 */
class MioCallForegroundService : Service() {

  inner class LocalBinder : Binder() {
    fun getService(): MioCallForegroundService = this@MioCallForegroundService
  }

  private val binder = LocalBinder()
  private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
    Log.w(TAG, "Call FGS coroutine error: ${throwable.javaClass.simpleName}")
  }
  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + exceptionHandler)
  private var wakeLock: PowerManager.WakeLock? = null
  private var wifiLock: WifiManager.WifiLock? = null
  private var lockRenewalJob: Job? = null
  private var networkCallback: ConnectivityManager.NetworkCallback? = null
  private var isForegroundStarted = false

  override fun onBind(intent: Intent?): IBinder = binder

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_END_CALL -> {
        tryEnterMinimalForegroundIfNeeded()
        runCatching { CallSessionHolder.activeManager?.endCall(CallStatus.ENDED) }
        stopSelfCleanly()
        return START_NOT_STICKY
      }
      ACTION_START_OR_UPDATE -> {
        val activeCall = CallSessionHolder.activeManager?.activeCall?.value
        val peerName = activeCall?.peerName
          ?: intent.getStringExtra(EXTRA_PEER_NAME)?.takeIf { it.isNotBlank() }
          ?: MioCopy.APP_NAME
        val isVideo = activeCall?.let { it.type == CallType.VIDEO && it.isCameraEnabled }
          ?: intent.getBooleanExtra(EXTRA_IS_VIDEO, false)
        val includeCameraInFgs = isVideo
        val statusLabel = resolveStatusLabel(activeCall?.status, isOutgoing = activeCall?.isOutgoing == true)

        val promoted = promoteOrUpdateForeground(
          peerName = peerName,
          statusLabel = statusLabel,
          isConnected = activeCall?.status == CallStatus.CONNECTED,
          connectedAtMs = activeCall?.connectedAtMs ?: 0L,
          isVideo = isVideo,
          includeCameraInFgs = includeCameraInFgs,
        )
        if (!promoted || activeCall == null) {
          if (!promoted) {
            tryEnterMinimalForegroundIfNeeded()
          }
          stopSelfCleanly()
          return START_NOT_STICKY
        }

        acquireAndMaintainCallLocks()
        registerNetworkRecoveryCallback()
        return START_NOT_STICKY
      }
      null -> {
        val activeCall = CallSessionHolder.activeManager?.activeCall?.value
        if (activeCall == null) {
          tryEnterMinimalForegroundIfNeeded()
          stopSelfCleanly()
          return START_NOT_STICKY
        }
        val promoted = promoteOrUpdateForeground(
          peerName = activeCall.peerName,
          statusLabel = resolveStatusLabel(activeCall.status, isOutgoing = activeCall.isOutgoing),
          isConnected = activeCall.status == CallStatus.CONNECTED,
          connectedAtMs = activeCall.connectedAtMs,
          isVideo = activeCall.type == CallType.VIDEO && activeCall.isCameraEnabled,
          includeCameraInFgs = false,
        )
        if (!promoted) {
          stopSelfCleanly()
          return START_NOT_STICKY
        }
        acquireAndMaintainCallLocks()
        registerNetworkRecoveryCallback()
        return START_NOT_STICKY
      }
      else -> {
        if (CallSessionHolder.activeManager?.activeCall?.value == null) {
          tryEnterMinimalForegroundIfNeeded()
          stopSelfCleanly()
          return START_NOT_STICKY
        }
        return START_NOT_STICKY
      }
    }
  }

  override fun onTaskRemoved(rootIntent: Intent?) {
    val manager = CallSessionHolder.activeManager
    val activeCall = manager?.activeCall?.value
    if (activeCall != null) {
      CallSessionHolder.setMinimized(true)
      manager.onAppTaskRemovedWhileInCall()
      promoteOrUpdateForeground(
        peerName = activeCall.peerName,
        statusLabel = resolveStatusLabel(activeCall.status, isOutgoing = activeCall.isOutgoing),
        isConnected = activeCall.status == CallStatus.CONNECTED,
        connectedAtMs = activeCall.connectedAtMs,
        isVideo = activeCall.type == CallType.VIDEO,
        includeCameraInFgs = false,
      )
      acquireAndMaintainCallLocks()
      registerNetworkRecoveryCallback()
      return
    }
    stopSelfCleanly()
    super.onTaskRemoved(rootIntent)
  }

  private fun resolveStatusLabel(status: CallStatus?, isOutgoing: Boolean): String = when (status) {
    CallStatus.RINGING -> MioCopy.CALL_STATUS_RINGING
    CallStatus.CONNECTING -> if (isOutgoing) MioCopy.CALL_STATUS_CALLING else MioCopy.CALL_STATUS_CONNECTING
    CallStatus.CONNECTED -> MioCopy.CALL_BANNER_CONNECTED
    else -> if (isOutgoing) MioCopy.CALL_STATUS_CALLING else MioCopy.CALL_BANNER_CONNECTING
  }

  private fun promoteOrUpdateForeground(
    peerName: String,
    statusLabel: String,
    isConnected: Boolean,
    connectedAtMs: Long,
    isVideo: Boolean,
    includeCameraInFgs: Boolean,
  ): Boolean {
    val notification = buildMinimalCallForegroundNotification(
      peerName = peerName,
      statusLabel = statusLabel,
      isConnected = isConnected,
      connectedAtMs = connectedAtMs,
    )

    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
      return runCatching {
        ServiceCompat.startForeground(
          this,
          ONGOING_CALL_NOTIFICATION_ID,
          notification,
          0,
        )
        isForegroundStarted = true
      }.onFailure { err ->
        Log.w(TAG, "Unable to enter foreground for call: ${err.javaClass.simpleName}")
      }.isSuccess
    }

    val candidates = buildList {
      add(resolveAllowedFgsTypes(includeCamera = includeCameraInFgs, includePhoneCall = true))
      add(resolveAllowedFgsTypes(includeCamera = false, includePhoneCall = true))
      add(resolveAllowedFgsTypes(includeCamera = false, includePhoneCall = false))
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
        hasPermission(Manifest.permission.MANAGE_OWN_CALLS)
      ) {
        add(ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL)
      }
    }.filter { it != 0 }.distinct()

    if (candidates.isEmpty()) {
      Log.w(TAG, "Missing microphone/call permission for call foreground service")
      return false
    }

    for (fgsTypes in candidates) {
      val started = runCatching {
        ServiceCompat.startForeground(
          this,
          ONGOING_CALL_NOTIFICATION_ID,
          notification,
          fgsTypes,
        )
        isForegroundStarted = true
      }.onFailure { err ->
        Log.w(TAG, "FGS start attempt failed for mask=$fgsTypes: ${err.javaClass.simpleName}")
      }.isSuccess
      if (started) return true
    }

    return false
  }

  override fun onDestroy() {
    unregisterNetworkRecoveryCallback()
    releaseCallLocks()
    serviceScope.cancel()
    isForegroundStarted = false
    runCatching {
      NotificationManagerCompat.from(applicationContext)
        .cancel(ONGOING_CALL_NOTIFICATION_ID)
    }
    super.onDestroy()
  }

  private fun buildMinimalCallForegroundNotification(
    peerName: String,
    statusLabel: String,
    isConnected: Boolean,
    connectedAtMs: Long,
  ): Notification {
    return MioNotificationHelper.buildOngoingCallNotification(
      context = applicationContext,
      peerName = peerName,
      statusLabel = statusLabel,
      isConnected = isConnected,
      connectedAtMs = connectedAtMs,
    )
  }

  private fun tryEnterMinimalForegroundIfNeeded() {
    if (isForegroundStarted) return
    val notification = buildMinimalCallForegroundNotification(
      peerName = MioCopy.APP_NAME,
      statusLabel = MioCopy.CALL_BANNER_CONNECTING,
      isConnected = false,
      connectedAtMs = 0L,
    )
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
      runCatching {
        ServiceCompat.startForeground(
          this,
          ONGOING_CALL_NOTIFICATION_ID,
          notification,
          0,
        )
        isForegroundStarted = true
      }
      return
    }
    val fgsTypes = resolveAllowedFgsTypes(includeCamera = false, includePhoneCall = true)
    if (fgsTypes != 0) {
      runCatching {
        ServiceCompat.startForeground(
          this,
          ONGOING_CALL_NOTIFICATION_ID,
          notification,
          fgsTypes,
        )
        isForegroundStarted = true
      }
    }
  }

  private fun stopSelfCleanly() {
    unregisterNetworkRecoveryCallback()
    releaseCallLocks()
    if (isForegroundStarted) {
      runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
      isForegroundStarted = false
    }
    stopSelf()
  }

  private fun hasPermission(permission: String): Boolean {
    return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
  }

  private fun resolveAllowedFgsTypes(
    includeCamera: Boolean,
    includePhoneCall: Boolean,
  ): Int {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
      return 0
    }
    var types = 0
    if (includePhoneCall &&
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
      hasPermission(Manifest.permission.MANAGE_OWN_CALLS)
    ) {
      types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
    }
    if (hasPermission(Manifest.permission.RECORD_AUDIO)) {
      types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
    }
    if (includeCamera && hasPermission(Manifest.permission.CAMERA)) {
      types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
    }
    return types
  }

  private fun acquireAndMaintainCallLocks() {
    acquireCallLocks()
    if (lockRenewalJob?.isActive == true) return
    lockRenewalJob = serviceScope.launch {
      while (isActive) {
        delay(LOCK_RENEWAL_INTERVAL_MS)
        if (CallSessionHolder.activeManager?.activeCall?.value == null) {
          break
        }
        acquireCallLocks(forceRefreshWakeLock = true)
      }
    }
  }

  @SuppressLint("WakelockTimeout")
  private fun acquireCallLocks(forceRefreshWakeLock: Boolean = false) {
    runCatching {
      val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
      if (wakeLock == null) {
        wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)?.apply {
          setReferenceCounted(false)
        }
      }
      val lock = wakeLock
      if (lock != null && (forceRefreshWakeLock || !lock.isHeld)) {
        lock.acquire(WAKELOCK_LEASE_MS)
      }
    }
    runCatching {
      if (wifiLock?.isHeld != true) {
        val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          WifiManager.WIFI_MODE_FULL_LOW_LATENCY
        } else {
          @Suppress("DEPRECATION")
          WifiManager.WIFI_MODE_FULL_HIGH_PERF
        }
        wifiLock = wm?.createWifiLock(mode, WIFI_LOCK_TAG)?.apply {
          setReferenceCounted(false)
          acquire()
        }
      }
    }
  }

  private fun releaseCallLocks() {
    lockRenewalJob?.cancel()
    lockRenewalJob = null
    runCatching {
      if (wakeLock?.isHeld == true) {
        wakeLock?.release()
      }
    }
    wakeLock = null
    runCatching {
      if (wifiLock?.isHeld == true) {
        wifiLock?.release()
      }
    }
    wifiLock = null
  }

  private fun registerNetworkRecoveryCallback() {
    if (networkCallback != null) return
    val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
    var activeNetworkRef: Network? = null
    var lastTransportSignature = -1

    fun computeTransportSignature(caps: NetworkCapabilities?): Int {
      if (caps == null) return 0
      var sig = 0
      if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) sig = sig or 1
      if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) sig = sig or 2
      if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) sig = sig or 4
      if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) sig = sig or 8
      if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) sig = sig or 16
      return sig
    }

    val callback = object : ConnectivityManager.NetworkCallback() {
      override fun onAvailable(network: Network) {
        val networkChanged = activeNetworkRef != null && activeNetworkRef != network
        activeNetworkRef = network
        lastTransportSignature = computeTransportSignature(
          runCatching { cm.getNetworkCapabilities(network) }.getOrNull(),
        )
        if (networkChanged) {
          CallSessionHolder.activeManager?.onNetworkTransportChanged()
        } else {
          CallSessionHolder.activeManager?.onNetworkRestored()
        }
      }

      override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
        val nextSig = computeTransportSignature(networkCapabilities)
        val previousSig = lastTransportSignature
        val isNewNetwork = activeNetworkRef != null && activeNetworkRef != network
        activeNetworkRef = network
        lastTransportSignature = nextSig
        val transportBitsChanged = previousSig >= 0 && (previousSig and 15) != (nextSig and 15)
        val becameValidated = previousSig >= 0 && (previousSig and 16) == 0 && (nextSig and 16) != 0
        if (isNewNetwork || transportBitsChanged || becameValidated) {
          CallSessionHolder.activeManager?.onNetworkTransportChanged()
        }
      }

      override fun onLost(network: Network) {
        if (activeNetworkRef == null || activeNetworkRef == network) {
          activeNetworkRef = null
          lastTransportSignature = -1
          CallSessionHolder.activeManager?.onNetworkTransportLost()
        }
      }
    }

    val registered = runCatching {
      cm.registerDefaultNetworkCallback(callback)
    }.recoverCatching {
      val request = NetworkRequest.Builder()
        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        .build()
      cm.registerNetworkCallback(request, callback)
    }.isSuccess
    if (registered) {
      networkCallback = callback
    }
  }

  private fun unregisterNetworkRecoveryCallback() {
    val cb = networkCallback ?: return
    networkCallback = null
    val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
    runCatching { cm.unregisterNetworkCallback(cb) }
  }

  companion object {
    const val ACTION_START_OR_UPDATE = "com.example.action.CALL_FGS_START_OR_UPDATE"
    const val ACTION_END_CALL = "com.example.action.CALL_FGS_END"
    const val ACTION_OPEN_ACTIVE_CALL = "com.example.action.OPEN_ACTIVE_CALL"
    const val EXTRA_PEER_NAME = "extra_peer_name"
    const val EXTRA_IS_VIDEO = "extra_is_video"

    const val CHANNEL_ONGOING_CALLS = "ongoing_calls"
    const val ONGOING_CALL_NOTIFICATION_ID = 42002

    private const val TAG = "MioCallFgs"
    private const val WAKE_LOCK_TAG = "Mio:ActiveCallWakeLock"
    private const val WIFI_LOCK_TAG = "Mio:ActiveCallWifiLock"
    private const val WAKELOCK_LEASE_MS = 12 * 60 * 60 * 1000L
    private const val LOCK_RENEWAL_INTERVAL_MS = 5 * 60 * 1000L

    fun startOrUpdate(context: Context, peerName: String, isVideo: Boolean) {
      val appCtx = context.applicationContext
      if (!canAttemptStartForeground(appCtx)) {
        Log.w(TAG, "Skipping FGS start until call/mic permission is available")
        return
      }
      val intent = Intent(appCtx, MioCallForegroundService::class.java).apply {
        action = ACTION_START_OR_UPDATE
        putExtra(EXTRA_PEER_NAME, peerName)
        putExtra(EXTRA_IS_VIDEO, isVideo)
      }
      runCatching {
        ContextCompat.startForegroundService(appCtx, intent)
      }.onFailure { err ->
        Log.w(TAG, "startForegroundService failed: ${err.javaClass.simpleName}")
      }
    }

    private fun canAttemptStartForeground(context: Context): Boolean {
      if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return true
      val hasMic = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.RECORD_AUDIO,
      ) == PackageManager.PERMISSION_GRANTED
      if (hasMic) return true
      return Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
        ContextCompat.checkSelfPermission(
          context,
          Manifest.permission.MANAGE_OWN_CALLS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun stop(context: Context) {
      val appCtx = context.applicationContext
      runCatching {
        appCtx.stopService(Intent(appCtx, MioCallForegroundService::class.java))
      }
      runCatching {
        NotificationManagerCompat.from(appCtx)
          .cancel(ONGOING_CALL_NOTIFICATION_ID)
      }
    }
  }
}
