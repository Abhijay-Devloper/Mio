package com.example.core.calls

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.model.CallAudioRoute
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class CallAudioSnapshot(
  val activeRoute: CallAudioRoute = CallAudioRoute.EARPIECE,
  val isBluetoothAvailable: Boolean = false,
  val bluetoothDeviceName: String? = null,
)

/**
 * Manages Android voice-communication audio routing across Bluetooth (headsets & hearing devices),
 * earpiece, and loudspeaker, plus automatic Bluetooth detection/switching, audio focus recovery,
 * microphone mute state, and incoming ringtone playback.
 */
class CallAudioController(context: Context) {

  private val appContext = context.applicationContext
  private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
  private val mainHandler = Handler(Looper.getMainLooper())

  private val _audioState = MutableStateFlow(CallAudioSnapshot())
  val audioState: StateFlow<CallAudioSnapshot> = _audioState.asStateFlow()

  private var previousMode: Int = AudioManager.MODE_NORMAL
  private var previousSpeaker: Boolean = false
  private var previousMicMute: Boolean = false
  private var audioFocusRequest: AudioFocusRequest? = null
  private var activeRingtone: Ringtone? = null
  private var outgoingRingbackTone: android.media.ToneGenerator? = null
  private var outgoingRingbackRunnable: Runnable? = null
  private var isOutgoingRingbackActive: Boolean = false
  private var isConfigured: Boolean = false
  private var isCallActive: Boolean = false

  private var userPreferredNonBtRoute: CallAudioRoute = CallAudioRoute.EARPIECE
  private var currentDesiredRoute: CallAudioRoute = CallAudioRoute.EARPIECE
  private var wasBluetoothConnected: Boolean = false

  private var audioDeviceCallback: AudioDeviceCallback? = null
  private var communicationDeviceListener: Any? = null
  private var scoReceiver: BroadcastReceiver? = null

  private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
    if (!isCallActive) return@OnAudioFocusChangeListener
    if (focusChange == AudioManager.AUDIOFOCUS_GAIN) {
      reapplyCurrentRoute()
    }
  }

  fun startCallAudio(speakerOn: Boolean) {
    val am = audioManager ?: return
    isCallActive = true
    userPreferredNonBtRoute = if (speakerOn) CallAudioRoute.SPEAKER else CallAudioRoute.EARPIECE
    runCatching {
      if (!isConfigured) {
        previousMode = am.mode
        @Suppress("DEPRECATION")
        previousSpeaker = am.isSpeakerphoneOn
        previousMicMute = am.isMicrophoneMute
        isConfigured = true
      }

      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val attrs = AudioAttributes.Builder()
          .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
          .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
          .build()
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
          .setAudioAttributes(attrs)
          .setOnAudioFocusChangeListener(audioFocusChangeListener, mainHandler)
          .setWillPauseWhenDucked(false)
          .build()
        audioFocusRequest = req
        am.requestAudioFocus(req)
      } else {
        @Suppress("DEPRECATION")
        am.requestAudioFocus(
          audioFocusChangeListener,
          AudioManager.STREAM_VOICE_CALL,
          AudioManager.AUDIOFOCUS_GAIN_TRANSIENT,
        )
      }

      am.mode = AudioManager.MODE_IN_COMMUNICATION
      am.isMicrophoneMute = false

      registerAudioMonitoring(am)

      val btDevice = findBluetoothAudioDevice(am)
      wasBluetoothConnected = btDevice != null
      val initialRoute = if (btDevice != null) {
        CallAudioRoute.BLUETOOTH
      } else {
        userPreferredNonBtRoute
      }
      setAudioRoute(initialRoute)
    }.onFailure { err ->
      Log.w(TAG, "Unable to configure call audio: ${err.javaClass.simpleName}")
    }
  }

  fun setAudioRoute(route: CallAudioRoute) {
    val am = audioManager ?: return
    runCatching {
      if (am.mode != AudioManager.MODE_IN_COMMUNICATION) {
        am.mode = AudioManager.MODE_IN_COMMUNICATION
      }

      val btDevice = findBluetoothAudioDevice(am)
      val btAvailable = btDevice != null
      val btName = btDevice?.let(::extractDeviceName)

      val effectiveRoute = when (route) {
        CallAudioRoute.BLUETOOTH -> {
          if (btDevice != null) {
            applyBluetoothRoute(am, btDevice)
            CallAudioRoute.BLUETOOTH
          } else {
            applyNonBluetoothRoute(am, userPreferredNonBtRoute)
            userPreferredNonBtRoute
          }
        }
        CallAudioRoute.SPEAKER -> {
          userPreferredNonBtRoute = CallAudioRoute.SPEAKER
          applyNonBluetoothRoute(am, CallAudioRoute.SPEAKER)
          CallAudioRoute.SPEAKER
        }
        CallAudioRoute.EARPIECE -> {
          userPreferredNonBtRoute = CallAudioRoute.EARPIECE
          applyNonBluetoothRoute(am, CallAudioRoute.EARPIECE)
          CallAudioRoute.EARPIECE
        }
      }

      currentDesiredRoute = effectiveRoute
      wasBluetoothConnected = btAvailable
      _audioState.value = CallAudioSnapshot(
        activeRoute = effectiveRoute,
        isBluetoothAvailable = btAvailable,
        bluetoothDeviceName = btName,
      )
    }.onFailure { err ->
      Log.w(TAG, "Unable to set audio route=$route: ${err.javaClass.simpleName}")
    }
  }

  fun setSpeakerphone(enabled: Boolean) {
    setAudioRoute(if (enabled) CallAudioRoute.SPEAKER else CallAudioRoute.EARPIECE)
  }

  fun reapplyCurrentRoute() {
    if (!isCallActive) return
    setAudioRoute(currentDesiredRoute)
  }

  fun reapplyDesiredSpeakerphone() {
    reapplyCurrentRoute()
  }

  fun refreshBluetoothDevices(autoSwitchOnNewConnect: Boolean = true) {
    val am = audioManager ?: return
    if (!isCallActive) return
    val btDevice = findBluetoothAudioDevice(am)
    val btAvailable = btDevice != null
    val btName = btDevice?.let(::extractDeviceName)

    if (btAvailable && !wasBluetoothConnected && autoSwitchOnNewConnect) {
      // Automatically route audio to Bluetooth when a Bluetooth/hearing device connects
      setAudioRoute(CallAudioRoute.BLUETOOTH)
      return
    }

    if (!btAvailable && currentDesiredRoute == CallAudioRoute.BLUETOOTH) {
      setAudioRoute(userPreferredNonBtRoute)
      return
    }

    wasBluetoothConnected = btAvailable
    _audioState.value = _audioState.value.copy(
      isBluetoothAvailable = btAvailable,
      bluetoothDeviceName = btName,
    )
  }

  fun setMicrophoneMuted(muted: Boolean) {
    runCatching {
      audioManager?.isMicrophoneMute = muted
    }
  }

  fun startIncomingRingtone() {
    stopIncomingRingtone()
    runCatching {
      val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        ?: return
      val ringtone = RingtoneManager.getRingtone(appContext, uri) ?: return
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        ringtone.isLooping = true
      }
      ringtone.play()
      activeRingtone = ringtone
    }
  }

  fun stopIncomingRingtone() {
    runCatching {
      activeRingtone?.stop()
    }
    activeRingtone = null
  }

  /**
   * Plays WhatsApp-style outgoing ringback tone on the active call audio route once the
   * callee's device has acknowledged the invite and transitioned the call to RINGING.
   */
  fun startOutgoingRingback() {
    if (isOutgoingRingbackActive) return
    isOutgoingRingbackActive = true
    val cycleRunnable = object : Runnable {
      override fun run() {
        if (!isOutgoingRingbackActive || !isCallActive) return
        runCatching {
          outgoingRingbackTone?.release()
          val toneGen = android.media.ToneGenerator(AudioManager.STREAM_VOICE_CALL, RINGBACK_VOLUME)
          outgoingRingbackTone = toneGen
          toneGen.startTone(android.media.ToneGenerator.TONE_SUP_RINGTONE, RINGBACK_TONE_ON_MS)
        }
        mainHandler.postDelayed(this, RINGBACK_CYCLE_MS)
      }
    }
    outgoingRingbackRunnable = cycleRunnable
    mainHandler.post(cycleRunnable)
  }

  fun stopOutgoingRingback() {
    isOutgoingRingbackActive = false
    outgoingRingbackRunnable?.let { mainHandler.removeCallbacks(it) }
    outgoingRingbackRunnable = null
    runCatching {
      outgoingRingbackTone?.stopTone()
      outgoingRingbackTone?.release()
    }
    outgoingRingbackTone = null
  }

  fun restore() {
    stopIncomingRingtone()
    stopOutgoingRingback()
    isCallActive = false
    val am = audioManager
    if (am != null) {
      unregisterAudioMonitoring(am)
      runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          am.clearCommunicationDevice()
        } else {
          @Suppress("DEPRECATION")
          am.stopBluetoothSco()
          @Suppress("DEPRECATION")
          am.isBluetoothScoOn = false
        }
        if (isConfigured) {
          am.mode = previousMode
          @Suppress("DEPRECATION")
          am.isSpeakerphoneOn = previousSpeaker
          am.isMicrophoneMute = previousMicMute
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
          audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
        } else {
          @Suppress("DEPRECATION")
          am.abandonAudioFocus(audioFocusChangeListener)
        }
      }
    }
    audioFocusRequest = null
    isConfigured = false
    wasBluetoothConnected = false
    currentDesiredRoute = CallAudioRoute.EARPIECE
    userPreferredNonBtRoute = CallAudioRoute.EARPIECE
    _audioState.value = CallAudioSnapshot()
  }

  private fun applyBluetoothRoute(am: AudioManager, btDevice: AudioDeviceInfo) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      val applied = am.setCommunicationDevice(btDevice)
      if (!applied) {
        am.clearCommunicationDevice()
        am.setCommunicationDevice(btDevice)
      }
      @Suppress("DEPRECATION")
      am.isSpeakerphoneOn = false
    } else {
      @Suppress("DEPRECATION")
      am.isSpeakerphoneOn = false
      if (btDevice.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) {
        @Suppress("DEPRECATION")
        am.startBluetoothSco()
        @Suppress("DEPRECATION")
        am.isBluetoothScoOn = true
      } else {
        // Pre-API 31 hearing aids route automatically in MODE_IN_COMMUNICATION when speaker/SCO are off
        @Suppress("DEPRECATION")
        am.stopBluetoothSco()
        @Suppress("DEPRECATION")
        am.isBluetoothScoOn = false
      }
    }
  }

  private fun applyNonBluetoothRoute(am: AudioManager, route: CallAudioRoute) {
    val speakerOn = route == CallAudioRoute.SPEAKER
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      val devices = am.availableCommunicationDevices
      val targetDevice = if (speakerOn) {
        devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
      } else {
        devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET }
          ?: devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES }
          ?: devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_USB_HEADSET }
          ?: devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
      }
      if (targetDevice != null) {
        val applied = am.setCommunicationDevice(targetDevice)
        if (applied) {
          @Suppress("DEPRECATION")
          am.isSpeakerphoneOn = speakerOn
          return
        }
      } else if (!speakerOn) {
        am.clearCommunicationDevice()
      }
    } else {
      @Suppress("DEPRECATION")
      am.stopBluetoothSco()
      @Suppress("DEPRECATION")
      am.isBluetoothScoOn = false
    }

    @Suppress("DEPRECATION")
    am.isSpeakerphoneOn = speakerOn
  }

  private fun findBluetoothAudioDevice(am: AudioManager): AudioDeviceInfo? {
    val candidates = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      am.availableCommunicationDevices
    } else {
      am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
    }
    return candidates
      .filter(::isBluetoothAudioDevice)
      .minByOrNull(::bluetoothPriority)
  }

  private fun isBluetoothAudioDevice(device: AudioDeviceInfo): Boolean {
    return when (device.type) {
      AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> true
      else -> {
        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && device.type == AudioDeviceInfo.TYPE_HEARING_AID) ||
          (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && device.type == AudioDeviceInfo.TYPE_BLE_HEADSET) ||
          (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && device.type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
      }
    }
  }

  private fun bluetoothPriority(device: AudioDeviceInfo): Int {
    return when {
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && device.type == AudioDeviceInfo.TYPE_BLE_HEADSET -> 0
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && device.type == AudioDeviceInfo.TYPE_HEARING_AID -> 1
      device.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> 2
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && device.type == AudioDeviceInfo.TYPE_BLE_SPEAKER -> 3
      else -> 4
    }
  }

  private fun extractDeviceName(device: AudioDeviceInfo): String? {
    return runCatching {
      device.productName?.toString()?.trim()?.takeIf { it.isNotBlank() }
    }.getOrNull()
  }

  private fun registerAudioMonitoring(am: AudioManager) {
    if (audioDeviceCallback == null) {
      val cb = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
          if (!isCallActive) return
          val hasNewBt = addedDevices?.any(::isBluetoothAudioDevice) == true
          refreshBluetoothDevices(autoSwitchOnNewConnect = hasNewBt)
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
          if (!isCallActive) return
          refreshBluetoothDevices(autoSwitchOnNewConnect = false)
        }
      }
      audioDeviceCallback = cb
      am.registerAudioDeviceCallback(cb, mainHandler)
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && communicationDeviceListener == null) {
      val listener = AudioManager.OnCommunicationDeviceChangedListener { device ->
        if (!isCallActive) return@OnCommunicationDeviceChangedListener
        val btDevice = findBluetoothAudioDevice(am)
        val btAvailable = btDevice != null
        val btName = btDevice?.let(::extractDeviceName)
        val resolvedRoute = when {
          device != null && isBluetoothAudioDevice(device) -> CallAudioRoute.BLUETOOTH
          device?.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> CallAudioRoute.SPEAKER
          device != null -> CallAudioRoute.EARPIECE
          else -> currentDesiredRoute
        }
        currentDesiredRoute = resolvedRoute
        wasBluetoothConnected = btAvailable
        _audioState.value = CallAudioSnapshot(
          activeRoute = resolvedRoute,
          isBluetoothAvailable = btAvailable,
          bluetoothDeviceName = btName,
        )
      }
      communicationDeviceListener = listener
      runCatching {
        am.addOnCommunicationDeviceChangedListener(ContextCompat.getMainExecutor(appContext), listener)
      }
    } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && scoReceiver == null) {
      val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
          if (!isCallActive) return
          if (intent?.action == AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED) {
            refreshBluetoothDevices(autoSwitchOnNewConnect = false)
          }
        }
      }
      scoReceiver = receiver
      runCatching {
        appContext.registerReceiver(receiver, IntentFilter(AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED))
      }
    }
  }

  private fun unregisterAudioMonitoring(am: AudioManager) {
    audioDeviceCallback?.let { cb ->
      runCatching { am.unregisterAudioDeviceCallback(cb) }
    }
    audioDeviceCallback = null

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      val listener = communicationDeviceListener as? AudioManager.OnCommunicationDeviceChangedListener
      if (listener != null) {
        runCatching { am.removeOnCommunicationDeviceChangedListener(listener) }
      }
    }
    communicationDeviceListener = null

    scoReceiver?.let { receiver ->
      runCatching { appContext.unregisterReceiver(receiver) }
    }
    scoReceiver = null
  }

  fun playSoftClick() {
    runCatching {
      val toneGen = android.media.ToneGenerator(AudioManager.STREAM_VOICE_CALL, 75)
      toneGen.startTone(android.media.ToneGenerator.TONE_PROP_ACK, 100)
      mainHandler.postDelayed({
        runCatching { toneGen.release() }
      }, 150L)
    }
  }

  private companion object {
    const val TAG = "MioCallAudio"
    const val RINGBACK_VOLUME = 70
    const val RINGBACK_TONE_ON_MS = 1_800
    const val RINGBACK_CYCLE_MS = 4_000L
  }
}
