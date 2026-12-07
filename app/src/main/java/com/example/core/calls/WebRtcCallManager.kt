package com.example.core.calls

import android.content.Context
import android.util.Log
import com.example.R
import com.example.core.config.MioConstants
import com.example.core.config.MioCopy
import com.example.core.notifications.MioNotificationHelper
import com.example.core.notifications.OkHttpPushNotificationRelay
import com.example.core.notifications.PushNotificationRelay
import com.example.data.model.ActiveCallUiState
import com.example.data.model.CallAudioRoute
import com.example.data.model.CallConnectionMode
import com.example.data.model.CallStatus
import com.example.data.model.CallType
import com.example.data.model.IceCandidateSignal
import com.example.data.model.IncomingCallInvite
import com.example.data.model.SessionDescriptionSignal
import com.example.data.model.UserProfile
import com.example.data.remote.CallSignalingService
import com.example.data.remote.IceServerProvider
import com.example.data.remote.MeteredIceServerProvider
import com.example.data.remote.RtdbCallSignalingRepository
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import org.webrtc.audio.JavaAudioDeviceModule
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Native Android WebRTC (RTCPeerConnection) service for 1-on-1 audio and video calls.
 * Supports all-night calls via DataChannel NAT keepalives, automatic ICE restarts with TURN refresh
 * across network transitions, IR proximity screen-off during earpiece voice calls, and automatic
 * Bluetooth/hearing-device audio routing.
 */
class WebRtcCallManager(
  context: Context,
  private val signaling: CallSignalingService = RtdbCallSignalingRepository(
    firestoreProvider = {
      FirebaseFirestore.getInstance(context.applicationContext.getString(R.string.firestore_database_id))
    },
  ),
  private val iceServerProvider: IceServerProvider = MeteredIceServerProvider(),
  private val audioController: CallAudioController = CallAudioController(context),
  private val proximityController: CallProximityController = CallProximityController(context),
  private val pushRelay: PushNotificationRelay = OkHttpPushNotificationRelay(),
) {

  private val appContext = context.applicationContext
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  private val _incomingInvite = MutableStateFlow<IncomingCallInvite?>(null)
  val incomingInvite: StateFlow<IncomingCallInvite?> = _incomingInvite.asStateFlow()

  private val _activeCall = MutableStateFlow<ActiveCallUiState?>(null)
  val activeCall: StateFlow<ActiveCallUiState?> = _activeCall.asStateFlow()

  private val _callErrorNotice = MutableStateFlow<String?>(null)
  val callErrorNotice: StateFlow<String?> = _callErrorNotice.asStateFlow()

  private var incomingWatchJob: Job? = null
  private var sessionWatchJob: Job? = null
  private var candidatesWatchJob: Job? = null
  private var ringTimeoutJob: Job? = null
  private var connectTimeoutJob: Job? = null
  private var disconnectGraceJob: Job? = null
  private var statsPollJob: Job? = null
  private var keepaliveJob: Job? = null

  private var eglBase: EglBase? = null
  private var peerConnectionFactory: PeerConnectionFactory? = null
  private var peerConnection: PeerConnection? = null
  private var localAudioSource: AudioSource? = null
  private var localAudioTrack: AudioTrack? = null
  private var localVideoSource: VideoSource? = null
  private var localVideoTrack: VideoTrack? = null
  private var remoteVideoTrack: VideoTrack? = null
  private var videoCapturer: CameraVideoCapturer? = null
  private var surfaceTextureHelper: SurfaceTextureHelper? = null
  private var keepaliveDataChannel: DataChannel? = null

  private var remoteDescriptionSet = false
  private var callSessionReadyForCandidates = false
  private val pendingRemoteCandidates = mutableListOf<IceCandidate>()
  private val pendingLocalCandidates = mutableListOf<IceCandidateSignal>()
  private val processedCandidateIds = mutableSetOf<String>()
  private var currentCallId: String? = null
  private var currentChatIdForCleanup: String? = null
  private var currentReceiverIdForCleanup: String? = null
  private var currentPeerUidForPush: String? = null
  private var watchedIncomingUid: String? = null
  private var isCurrentCaller: Boolean = false
  private var isEndingCall: Boolean = false
  private var wasCameraPausedByScreenLock: Boolean = false

  private var wasEverConnected: Boolean = false
  private var lastAppliedOfferSdp: String? = null
  private var lastAppliedAnswerSdp: String? = null
  private var lastIceRestartAtMs: Long = 0L
  private var recoveryStartMs: Long = 0L
  private var isIceRestartInFlight: Boolean = false
  private var lastIceConnectionState: PeerConnection.IceConnectionState? = null

  init {
    scope.launch {
      audioController.audioState.collect { audio ->
        val current = _activeCall.value ?: return@collect
        val updated = current.copy(
          audioRoute = audio.activeRoute,
          isSpeakerOn = audio.activeRoute == CallAudioRoute.SPEAKER,
          isBluetoothAvailable = audio.isBluetoothAvailable,
          bluetoothDeviceName = audio.bluetoothDeviceName,
        )
        if (updated != current) {
          _activeCall.value = updated
          TelecomCallBridge.setAudioRoute(updated.callId, audio.activeRoute)
          updateProximitySensorState(updated)
        }
      }
    }

    scope.launch {
      proximityController.isNearEar.collect { nearEar ->
        val current = _activeCall.value ?: return@collect
        if (current.isNearEar != nearEar) {
          _activeCall.value = current.copy(isNearEar = nearEar)
        }
      }
    }

    scope.launch {
      CallSessionHolder.isCallMinimized.collect {
        updateProximitySensorState(_activeCall.value)
      }
    }
  }

  fun clearCallErrorNotice() {
    _callErrorNotice.value = null
  }

  fun startIncomingCallListener(myUid: String) {
    if (!MioConstants.SAFE_ID_REGEX.matches(myUid)) {
      watchedIncomingUid = null
      incomingWatchJob?.cancel()
      _incomingInvite.value = null
      MioNotificationHelper.cancelIncomingCallNotification(appContext)
      return
    }
    if (watchedIncomingUid == myUid && incomingWatchJob?.isActive == true) {
      return
    }
    watchedIncomingUid = myUid
    incomingWatchJob?.cancel()
    incomingWatchJob = scope.launch {
      signaling.observeIncomingCalls(myUid)
        .catch { err ->
          Log.w(TAG, "Incoming call listener error: ${err.javaClass.simpleName}")
        }
        .collect { invite ->
        val inActiveCall = _activeCall.value != null
        val filtered = if (inActiveCall) null else invite
        val previousId = _incomingInvite.value?.callId
        _incomingInvite.value = filtered
        if (filtered != null) {
          if (filtered.callId != previousId) {
            audioController.startIncomingRingtone()
          }
        } else {
          audioController.stopIncomingRingtone()
          MioNotificationHelper.cancelIncomingCallNotification(appContext)
        }
      }
    }
  }

  fun presentIncomingInviteFromPush(invite: IncomingCallInvite) {
    if (_activeCall.value != null) return
    signaling.registerIncomingCallContext(invite.callId, invite.chatId, invite.transport)
    val previousId = _incomingInvite.value?.callId
    _incomingInvite.value = invite
    if (previousId != invite.callId) {
      audioController.startIncomingRingtone()
    }
  }

  fun clearIncomingInviteIfMatches(callId: String) {
    MioNotificationHelper.cancelIncomingCallNotification(appContext)
    if (_incomingInvite.value?.callId == callId) {
      _incomingInvite.value = null
      audioController.stopIncomingRingtone()
    }
  }

  fun onPendingIncomingInvitePresented(invite: IncomingCallInvite) {
    if (_activeCall.value != null) return
    audioController.startIncomingRingtone()
  }

  fun stopPendingRingtone() {
    if (_activeCall.value == null && _incomingInvite.value == null) {
      audioController.stopIncomingRingtone()
    }
  }

  fun onAppForegrounded() {
    val invite = _incomingInvite.value
    if (invite != null && _activeCall.value == null) {
      audioController.startIncomingRingtone()
    }
    val current = _activeCall.value
    if (current != null) {
      if (wasCameraPausedByScreenLock && current.type == CallType.VIDEO && !current.isCameraEnabled) {
        wasCameraPausedByScreenLock = false
        val track = localVideoTrack
        val capturer = videoCapturer
        if (track != null && capturer != null) {
          track.setEnabled(true)
          scope.launch(Dispatchers.IO) {
            runCatching { capturer.startCapture(VIDEO_WIDTH, VIDEO_HEIGHT, VIDEO_FPS) }
          }
          _activeCall.value = current.copy(isCameraEnabled = true)
        }
      }
      val updated = _activeCall.value ?: current
      MioCallForegroundService.startOrUpdate(
        context = appContext,
        peerName = updated.peerName,
        isVideo = updated.type == CallType.VIDEO && updated.isCameraEnabled,
      )
      audioController.reapplyCurrentRoute()
      TelecomCallBridge.setAudioRoute(updated.callId, updated.audioRoute)
      updateProximitySensorState(updated)
    }
  }

  fun onAppBackgrounded(isScreenInteractive: Boolean = true) {
    val invite = _incomingInvite.value
    if (invite != null && _activeCall.value == null) {
      audioController.stopIncomingRingtone()
    }
    val current = _activeCall.value ?: return
    if (!isScreenInteractive && current.type == CallType.VIDEO && current.isCameraEnabled) {
      wasCameraPausedByScreenLock = true
      localVideoTrack?.setEnabled(false)
      val capturer = videoCapturer
      scope.launch(Dispatchers.IO) {
        runCatching { capturer?.stopCapture() }
      }
      _activeCall.value = current.copy(isCameraEnabled = false)
      MioCallForegroundService.startOrUpdate(
        context = appContext,
        peerName = current.peerName,
        isVideo = false,
      )
    }
  }

  fun onNetworkRestored() {
    val current = _activeCall.value
    if (current == null || isEndingCall) return
    signaling.ensureOnline()
    if (wasEverConnected && current.callId == currentCallId) {
      val iceState = lastIceConnectionState
      if (iceState != PeerConnection.IceConnectionState.CONNECTED &&
        iceState != PeerConnection.IceConnectionState.COMPLETED
      ) {
        triggerIceRestart("network_restored")
      }
    }
  }

  fun startCall(
    callerProfile: UserProfile,
    receiverId: String,
    receiverName: String,
    receiverUsername: String,
    chatId: String,
    isVideo: Boolean,
  ) {
    if (_activeCall.value != null) return
    if (
      !MioConstants.SAFE_ID_REGEX.matches(callerProfile.uid) ||
      !MioConstants.SAFE_ID_REGEX.matches(receiverId) ||
      callerProfile.uid == receiverId
    ) {
      return
    }

    audioController.stopIncomingRingtone()
    MioNotificationHelper.cancelIncomingCallNotification(appContext)
    _incomingInvite.value = null
    CallSessionHolder.setMinimized(false)

    val callId = UUID.randomUUID().toString().replace("-", "")
    val callType = if (isVideo) CallType.VIDEO else CallType.AUDIO
    resetSessionTracking(
      callId = callId,
      chatId = chatId,
      receiverId = receiverId,
      peerUidForPush = receiverId,
      isCaller = true,
    )

    val egl = ensureEglBase()
    val resolvedPeerName = receiverName.ifBlank { receiverUsername }
    val initialAudio = audioController.audioState.value
    val initialRoute = if (initialAudio.isBluetoothAvailable) {
      CallAudioRoute.BLUETOOTH
    } else if (isVideo) {
      CallAudioRoute.SPEAKER
    } else {
      CallAudioRoute.EARPIECE
    }

    val initialUiState = ActiveCallUiState(
      callId = callId,
      chatId = chatId,
      peerUid = receiverId,
      peerName = resolvedPeerName,
      peerUsername = receiverUsername,
      isOutgoing = true,
      type = callType,
      status = CallStatus.CONNECTING,
      isCameraEnabled = isVideo,
      isSpeakerOn = initialRoute == CallAudioRoute.SPEAKER,
      audioRoute = initialRoute,
      isBluetoothAvailable = initialAudio.isBluetoothAvailable,
      bluetoothDeviceName = initialAudio.bluetoothDeviceName,
      isHardwareProximitySupported = proximityController.isHardwareProximityWakeLockSupported,
      isUsingFrontCamera = true,
      eglContext = egl.eglBaseContext,
    )
    _activeCall.value = initialUiState
    updateProximitySensorState(initialUiState)

    MioCallForegroundService.startOrUpdate(appContext, resolvedPeerName, isVideo)
    TelecomCallBridge.startOutgoingCall(appContext, callId, resolvedPeerName, isVideo)

    scope.launch {
      try {
        audioController.startCallAudio(speakerOn = isVideo)
        val iceServers = iceServerProvider.buildIceServers()
        if (currentCallId != callId || isEndingCall) return@launch

        val pc = createPeerConnectionAndTracks(
          callId = callId,
          isCaller = true,
          isVideo = isVideo,
          iceServers = iceServers,
        )
        peerConnection = pc
        audioController.reapplyCurrentRoute()
        TelecomCallBridge.setAudioRoute(callId, audioController.audioState.value.activeRoute)

        val offerConstraints = buildOfferConstraints(isVideo = isVideo, iceRestart = false)
        val offerSdp = pc.createOfferAwait(offerConstraints)
        pc.setLocalDescriptionAwait(offerSdp)

        signaling.createOutgoingCall(
          callId = callId,
          chatId = chatId,
          callerId = callerProfile.uid,
          callerName = callerProfile.displayName.ifBlank { callerProfile.username },
          callerUsername = callerProfile.username,
          receiverId = receiverId,
          type = callType,
          offer = SessionDescriptionSignal(
            type = offerSdp.type.canonicalForm(),
            sdp = offerSdp.description,
          ),
        )
        callSessionReadyForCandidates = true
        flushPendingLocalCandidates(callId, isCaller = true)
        signaling.armDisconnectCleanup(callId, receiverId)
        scope.launch {
          pushRelay.notifyIncomingCall(
            callId = callId,
            chatId = chatId,
            recipientUid = receiverId,
            callType = callType,
            transport = signaling.getCallTransport(callId),
          )
        }

        _activeCall.value = _activeCall.value?.let { state ->
          if (state.callId == callId && state.status == CallStatus.CONNECTING) {
            state.copy(status = CallStatus.RINGING)
          } else state
        }
        observeSignalingForCaller(callId)
        startRingTimeout(callId, receiverId)
      } catch (e: Exception) {
        Log.w(TAG, "Failed to start call: ${e.javaClass.simpleName}")
        _callErrorNotice.value = MioCopy.CALL_CONNECTION_FAILED
        endCall(reasonStatus = CallStatus.ENDED)
      }
    }
  }

  fun answerCall(invite: IncomingCallInvite, myUid: String) {
    if (_activeCall.value != null) return
    audioController.stopIncomingRingtone()
    MioNotificationHelper.cancelIncomingCallNotification(appContext)
    _incomingInvite.value = null
    CallSessionHolder.setMinimized(false)

    val callId = invite.callId
    val isVideo = invite.type == CallType.VIDEO
    resetSessionTracking(
      callId = callId,
      chatId = invite.chatId,
      receiverId = myUid,
      peerUidForPush = invite.callerId,
      isCaller = false,
    )
    callSessionReadyForCandidates = true
    signaling.registerIncomingCallContext(callId, invite.chatId, invite.transport)

    val egl = ensureEglBase()
    val initialAudio = audioController.audioState.value
    val initialRoute = if (initialAudio.isBluetoothAvailable) {
      CallAudioRoute.BLUETOOTH
    } else if (isVideo) {
      CallAudioRoute.SPEAKER
    } else {
      CallAudioRoute.EARPIECE
    }

    val initialUiState = ActiveCallUiState(
      callId = callId,
      chatId = invite.chatId,
      peerUid = invite.callerId,
      peerName = invite.callerName,
      peerUsername = invite.callerUsername,
      isOutgoing = false,
      type = invite.type,
      status = CallStatus.CONNECTING,
      isCameraEnabled = isVideo,
      isSpeakerOn = initialRoute == CallAudioRoute.SPEAKER,
      audioRoute = initialRoute,
      isBluetoothAvailable = initialAudio.isBluetoothAvailable,
      bluetoothDeviceName = initialAudio.bluetoothDeviceName,
      isHardwareProximitySupported = proximityController.isHardwareProximityWakeLockSupported,
      isUsingFrontCamera = true,
      eglContext = egl.eglBaseContext,
    )
    _activeCall.value = initialUiState
    updateProximitySensorState(initialUiState)

    MioCallForegroundService.startOrUpdate(appContext, invite.callerName, isVideo)
    TelecomCallBridge.reportIncomingCall(appContext, callId, invite.callerName, isVideo)

    scope.launch {
      try {
        signaling.updateCallStatus(callId, myUid, CallStatus.CONNECTING)
        signaling.removeIncomingInvite(myUid, callId)
        audioController.startCallAudio(speakerOn = isVideo)
        val iceServers = iceServerProvider.buildIceServers()
        if (currentCallId != callId || isEndingCall) return@launch

        val pc = createPeerConnectionAndTracks(
          callId = callId,
          isCaller = false,
          isVideo = isVideo,
          iceServers = iceServers,
        )
        peerConnection = pc
        audioController.reapplyCurrentRoute()
        TelecomCallBridge.setAudioRoute(callId, audioController.audioState.value.activeRoute)

        observeSignalingForReceiver(callId, myUid)
        startConnectTimeout(callId)
      } catch (e: Exception) {
        Log.w(TAG, "Failed to answer call: ${e.javaClass.simpleName}")
        _callErrorNotice.value = MioCopy.CALL_CONNECTION_FAILED
        endCall(reasonStatus = CallStatus.ENDED)
      }
    }
  }

  fun declineCall(invite: IncomingCallInvite, myUid: String) {
    audioController.stopIncomingRingtone()
    MioNotificationHelper.cancelIncomingCallNotification(appContext)
    _incomingInvite.value = null
    scope.launch {
      signaling.registerIncomingCallContext(invite.callId, invite.chatId, invite.transport)
      signaling.updateCallStatus(invite.callId, myUid, CallStatus.DECLINED)
      signaling.removeIncomingInvite(myUid, invite.callId)
      pushRelay.notifyCallEnded(
        callId = invite.callId,
        chatId = invite.chatId,
        recipientUid = invite.callerId,
        reason = CallStatus.DECLINED,
      )
    }
  }

  fun toggleMicMute() {
    val current = _activeCall.value ?: return
    val nextMuted = !current.isMicMuted
    localAudioTrack?.setEnabled(!nextMuted)
    audioController.setMicrophoneMuted(nextMuted)
    _activeCall.value = current.copy(isMicMuted = nextMuted)
  }

  fun toggleCameraEnabled() {
    val current = _activeCall.value ?: return
    val nextEnabled = !current.isCameraEnabled
    val track = localVideoTrack ?: return
    wasCameraPausedByScreenLock = false
    track.setEnabled(nextEnabled)
    val capturer = videoCapturer
    scope.launch(Dispatchers.IO) {
      runCatching {
        if (nextEnabled) {
          capturer?.startCapture(VIDEO_WIDTH, VIDEO_HEIGHT, VIDEO_FPS)
        } else {
          capturer?.stopCapture()
        }
      }
    }
    _activeCall.value = current.copy(isCameraEnabled = nextEnabled)
    MioCallForegroundService.startOrUpdate(
      context = appContext,
      peerName = current.peerName,
      isVideo = current.type == CallType.VIDEO && nextEnabled,
    )
  }

  fun switchCamera() {
    val current = _activeCall.value ?: return
    val capturer = videoCapturer ?: return
    capturer.switchCamera(
      object : CameraVideoCapturer.CameraSwitchHandler {
        override fun onCameraSwitchDone(isFrontCamera: Boolean) {
          _activeCall.value = _activeCall.value?.copy(isUsingFrontCamera = isFrontCamera)
        }

        override fun onCameraSwitchError(errorDescription: String?) {
          Log.w(TAG, "Camera switch failed: $errorDescription")
        }
      },
    )
  }

  fun setAudioRoute(route: CallAudioRoute) {
    val current = _activeCall.value ?: return
    if (current.type == CallType.VIDEO && route == CallAudioRoute.EARPIECE) {
      audioController.setAudioRoute(CallAudioRoute.SPEAKER)
      TelecomCallBridge.setAudioRoute(current.callId, CallAudioRoute.SPEAKER)
      return
    }
    if (route == CallAudioRoute.BLUETOOTH && !current.isBluetoothAvailable) {
      return
    }
    audioController.setAudioRoute(route)
    TelecomCallBridge.setAudioRoute(current.callId, route)
  }

  fun toggleSpeaker() {
    val current = _activeCall.value ?: return
    if (current.type == CallType.VIDEO) {
      val nextRoute = if (current.isBluetoothAvailable && current.audioRoute != CallAudioRoute.BLUETOOTH) {
        CallAudioRoute.BLUETOOTH
      } else {
        CallAudioRoute.SPEAKER
      }
      setAudioRoute(nextRoute)
      return
    }
    val nextRoute = if (current.audioRoute == CallAudioRoute.SPEAKER) {
      CallAudioRoute.EARPIECE
    } else {
      CallAudioRoute.SPEAKER
    }
    setAudioRoute(nextRoute)
  }

  fun endCall(reasonStatus: CallStatus = CallStatus.ENDED) {
    if (isEndingCall) return
    val callId = currentCallId ?: _activeCall.value?.callId
    val chatId = currentChatIdForCleanup ?: _activeCall.value?.chatId
    val receiverId = currentReceiverIdForCleanup
    val peerUid = currentPeerUidForPush ?: _activeCall.value?.peerUid
    isEndingCall = true
    wasCameraPausedByScreenLock = false

    ringTimeoutJob?.cancel()
    connectTimeoutJob?.cancel()
    disconnectGraceJob?.cancel()
    statsPollJob?.cancel()
    keepaliveJob?.cancel()
    sessionWatchJob?.cancel()
    candidatesWatchJob?.cancel()

    val wasCaller = isCurrentCaller
    val wasConnected = _activeCall.value?.status == CallStatus.CONNECTED
    proximityController.release()
    TelecomCallBridge.endCall(callId)
    releaseWebRtcResources()
    audioController.restore()
    MioNotificationHelper.cancelIncomingCallNotification(appContext)
    MioCallForegroundService.stop(appContext)
    CallSessionHolder.setMinimized(false)
    _activeCall.value = null
    currentCallId = null
    currentChatIdForCleanup = null
    currentReceiverIdForCleanup = null
    currentPeerUidForPush = null
    remoteDescriptionSet = false
    callSessionReadyForCandidates = false
    wasEverConnected = false
    lastAppliedOfferSdp = null
    lastAppliedAnswerSdp = null
    lastIceRestartAtMs = 0L
    recoveryStartMs = 0L
    isIceRestartInFlight = false
    lastIceConnectionState = null
    pendingRemoteCandidates.clear()
    pendingLocalCandidates.clear()
    processedCandidateIds.clear()

    if (!callId.isNullOrBlank()) {
      scope.launch {
        if (wasCaller && !wasConnected && !chatId.isNullOrBlank() && !peerUid.isNullOrBlank()) {
          pushRelay.notifyCallEnded(
            callId = callId,
            chatId = chatId,
            recipientUid = peerUid,
            reason = reasonStatus,
          )
        }
        signaling.updateCallStatus(callId, receiverId, reasonStatus)
        delay(CLEANUP_DELAY_MS)
        signaling.cleanupCallNodes(callId, receiverId)
      }
    }
  }

  /**
   * Pauses camera capture cleanly when the Activity task is removed from Recents so Android 14+
   * background camera restrictions never interrupt the active voice call and FGS.
   */
  fun onAppTaskRemovedWhileInCall() {
    val current = _activeCall.value ?: return
    if (current.type == CallType.VIDEO && current.isCameraEnabled) {
      localVideoTrack?.setEnabled(false)
      val capturer = videoCapturer
      scope.launch(Dispatchers.IO) {
        runCatching { capturer?.stopCapture() }
      }
      _activeCall.value = current.copy(isCameraEnabled = false)
    }
  }

  private fun resetSessionTracking(
    callId: String,
    chatId: String,
    receiverId: String,
    peerUidForPush: String,
    isCaller: Boolean,
  ) {
    isCurrentCaller = isCaller
    currentCallId = callId
    currentChatIdForCleanup = chatId
    currentReceiverIdForCleanup = receiverId
    currentPeerUidForPush = peerUidForPush
    isEndingCall = false
    wasCameraPausedByScreenLock = false
    remoteDescriptionSet = false
    callSessionReadyForCandidates = false
    wasEverConnected = false
    lastAppliedOfferSdp = null
    lastAppliedAnswerSdp = null
    lastIceRestartAtMs = 0L
    recoveryStartMs = 0L
    isIceRestartInFlight = false
    lastIceConnectionState = null
    pendingRemoteCandidates.clear()
    pendingLocalCandidates.clear()
    processedCandidateIds.clear()
  }

  private fun updateProximitySensorState(call: ActiveCallUiState?) {
    val shouldActivate = call != null &&
      !isEndingCall &&
      call.type == CallType.AUDIO &&
      call.audioRoute == CallAudioRoute.EARPIECE &&
      !CallSessionHolder.isCallMinimized.value
    proximityController.setActive(shouldActivate)
  }

  private fun observeSignalingForCaller(callId: String) {
    sessionWatchJob?.cancel()
    sessionWatchJob = scope.launch {
      signaling.observeCallSession(callId).collect { session ->
        if (session == null) {
          if (!isEndingCall && currentCallId == callId) {
            endCall(CallStatus.ENDED)
          }
          return@collect
        }

        if (session.status.isTerminal) {
          if (!isEndingCall && currentCallId == callId) {
            endCall(session.status)
          }
          return@collect
        }

        if (session.status == CallStatus.CONNECTING) {
          ringTimeoutJob?.cancel()
          if (!wasEverConnected) {
            _activeCall.value = _activeCall.value?.let { state ->
              if (state.status == CallStatus.RINGING) state.copy(status = CallStatus.CONNECTING) else state
            }
            startConnectTimeout(callId)
          } else {
            // Peer requested mid-call ICE restart after network loss
            triggerIceRestart("peer_requested_restart")
          }
        }

        val answer = session.answer
        val pc = peerConnection
        if (answer != null && answer.sdp != lastAppliedAnswerSdp && pc != null) {
          lastAppliedAnswerSdp = answer.sdp
          ringTimeoutJob?.cancel()
          if (!wasEverConnected) {
            _activeCall.value = _activeCall.value?.let { state ->
              if (state.status == CallStatus.RINGING) state.copy(status = CallStatus.CONNECTING) else state
            }
            startConnectTimeout(callId)
          }
          try {
            val remoteDesc = SessionDescription(SessionDescription.Type.ANSWER, answer.sdp)
            pc.setRemoteDescriptionAwait(remoteDesc)
            remoteDescriptionSet = true
            flushPendingCandidates(pc)
          } catch (e: Exception) {
            Log.w(TAG, "Applying remote answer failed: ${e.javaClass.simpleName}")
            if (!wasEverConnected) {
              _callErrorNotice.value = MioCopy.CALL_CONNECTION_FAILED
              endCall(CallStatus.ENDED)
            }
          }
        }
      }
    }

    candidatesWatchJob?.cancel()
    candidatesWatchJob = scope.launch {
      signaling.observeRemoteCandidates(callId, isCallerObservingReceiver = true).collect { cand ->
        handleIncomingIceCandidate(cand)
      }
    }
  }

  private fun observeSignalingForReceiver(callId: String, myUid: String) {
    sessionWatchJob?.cancel()
    sessionWatchJob = scope.launch {
      signaling.observeCallSession(callId).collect { session ->
        if (session == null) {
          if (!isEndingCall && currentCallId == callId) {
            endCall(CallStatus.ENDED)
          }
          return@collect
        }

        if (session.status.isTerminal) {
          if (!isEndingCall && currentCallId == callId) {
            endCall(session.status)
          }
          return@collect
        }

        val offer = session.offer
        val pc = peerConnection
        if (offer != null && offer.sdp != lastAppliedOfferSdp && pc != null) {
          lastAppliedOfferSdp = offer.sdp
          try {
            val remoteDesc = SessionDescription(SessionDescription.Type.OFFER, offer.sdp)
            pc.setRemoteDescriptionAwait(remoteDesc)
            remoteDescriptionSet = true
            flushPendingCandidates(pc)

            val answerConstraints = buildAnswerConstraints(isVideo = session.type == CallType.VIDEO)
            val answerSdp = pc.createAnswerAwait(answerConstraints)
            pc.setLocalDescriptionAwait(answerSdp)
            signaling.publishAnswer(
              callId = callId,
              receiverId = myUid,
              answer = SessionDescriptionSignal(
                type = answerSdp.type.canonicalForm(),
                sdp = answerSdp.description,
              ),
            )
            if (!wasEverConnected) {
              signaling.armDisconnectCleanup(callId, myUid)
              _activeCall.value = _activeCall.value?.let { state ->
                if (state.status != CallStatus.CONNECTED) state.copy(status = CallStatus.CONNECTING) else state
              }
            }
          } catch (e: Exception) {
            Log.w(TAG, "Answer negotiation failed: ${e.javaClass.simpleName}")
            if (!wasEverConnected) {
              _callErrorNotice.value = MioCopy.CALL_CONNECTION_FAILED
              endCall(CallStatus.ENDED)
            }
          }
        }
      }
    }

    candidatesWatchJob?.cancel()
    candidatesWatchJob = scope.launch {
      signaling.observeRemoteCandidates(callId, isCallerObservingReceiver = false).collect { cand ->
        handleIncomingIceCandidate(cand)
      }
    }
  }

  private fun handleIncomingIceCandidate(signal: IceCandidateSignal) {
    if (signal.id.isNotBlank() && !processedCandidateIds.add(signal.id)) return
    val ice = IceCandidate(signal.sdpMid, signal.sdpMLineIndex, signal.candidate)
    val pc = peerConnection
    if (remoteDescriptionSet && pc != null) {
      pc.addIceCandidate(ice)
    } else {
      pendingRemoteCandidates += ice
    }
  }

  private fun flushPendingCandidates(pc: PeerConnection) {
    pendingRemoteCandidates.forEach { pc.addIceCandidate(it) }
    pendingRemoteCandidates.clear()
  }

  private fun flushPendingLocalCandidates(callId: String, isCaller: Boolean) {
    val queued = pendingLocalCandidates.toList()
    pendingLocalCandidates.clear()
    queued.forEach { signal ->
      scope.launch {
        signaling.pushIceCandidate(
          callId = callId,
          isFromCaller = isCaller,
          candidate = signal,
        )
      }
    }
  }

  private fun buildRtcConfiguration(
    iceServers: List<PeerConnection.IceServer>,
  ): PeerConnection.RTCConfiguration {
    return PeerConnection.RTCConfiguration(iceServers).apply {
      sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
      iceTransportsType = PeerConnection.IceTransportsType.ALL
      continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
      iceBackupCandidatePairPingInterval = ICE_BACKUP_PING_INTERVAL_MS
      iceConnectionReceivingTimeout = ICE_RECEIVING_TIMEOUT_MS
    }
  }

  private fun buildOfferConstraints(isVideo: Boolean, iceRestart: Boolean): MediaConstraints {
    return MediaConstraints().apply {
      mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
      mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", if (isVideo) "true" else "false"))
      if (iceRestart) {
        mandatory.add(MediaConstraints.KeyValuePair("IceRestart", "true"))
      }
    }
  }

  private fun buildAnswerConstraints(isVideo: Boolean): MediaConstraints {
    return MediaConstraints().apply {
      mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
      mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", if (isVideo) "true" else "false"))
    }
  }

  private fun createPeerConnectionAndTracks(
    callId: String,
    isCaller: Boolean,
    isVideo: Boolean,
    iceServers: List<PeerConnection.IceServer>,
  ): PeerConnection {
    val factory = ensurePeerConnectionFactory()
    val egl = ensureEglBase()
    val rtcConfig = buildRtcConfiguration(iceServers)

    val observer = object : PeerConnection.Observer {
      override fun onSignalingChange(newState: PeerConnection.SignalingState?) = Unit

      override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState?) {
        scope.launch {
          if (isEndingCall || currentCallId != callId) return@launch
          lastIceConnectionState = newState
          when (newState) {
            PeerConnection.IceConnectionState.CONNECTED,
            PeerConnection.IceConnectionState.COMPLETED -> {
              markPeerConnected(callId, peerConnection)
            }
            PeerConnection.IceConnectionState.DISCONNECTED -> {
              scheduleDisconnectRecovery(callId, reason = "ice_disconnected", immediateRestart = false)
            }
            PeerConnection.IceConnectionState.FAILED -> {
              if (wasEverConnected) {
                scheduleDisconnectRecovery(callId, reason = "ice_failed", immediateRestart = true)
              } else {
                _callErrorNotice.value = MioCopy.CALL_CONNECTION_FAILED
                endCall(CallStatus.ENDED)
              }
            }
            PeerConnection.IceConnectionState.CLOSED -> {
              endCall(CallStatus.ENDED)
            }
            else -> Unit
          }
        }
      }

      override fun onConnectionChange(newState: PeerConnection.PeerConnectionState?) {
        scope.launch {
          if (isEndingCall || currentCallId != callId) return@launch
          when (newState) {
            PeerConnection.PeerConnectionState.CONNECTED -> {
              markPeerConnected(callId, peerConnection)
            }
            PeerConnection.PeerConnectionState.DISCONNECTED -> {
              scheduleDisconnectRecovery(callId, reason = "pc_disconnected", immediateRestart = false)
            }
            PeerConnection.PeerConnectionState.FAILED -> {
              if (wasEverConnected) {
                scheduleDisconnectRecovery(callId, reason = "pc_failed", immediateRestart = true)
              } else {
                _callErrorNotice.value = MioCopy.CALL_CONNECTION_FAILED
                endCall(CallStatus.ENDED)
              }
            }
            PeerConnection.PeerConnectionState.CLOSED -> {
              endCall(CallStatus.ENDED)
            }
            else -> Unit
          }
        }
      }

      override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
      override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState?) = Unit

      override fun onIceCandidate(candidate: IceCandidate?) {
        if (candidate == null || isEndingCall) return
        val signal = IceCandidateSignal(
          sdpMid = candidate.sdpMid ?: "",
          sdpMLineIndex = candidate.sdpMLineIndex,
          candidate = candidate.sdp,
        )
        scope.launch {
          if (isEndingCall || currentCallId != callId) return@launch
          if (!callSessionReadyForCandidates) {
            pendingLocalCandidates += signal
          } else {
            signaling.pushIceCandidate(
              callId = callId,
              isFromCaller = isCaller,
              candidate = signal,
            )
          }
        }
      }

      override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) = Unit
      override fun onAddStream(stream: MediaStream?) = Unit
      override fun onRemoveStream(stream: MediaStream?) = Unit

      override fun onDataChannel(dataChannel: DataChannel?) {
        if (dataChannel?.label() == KEEPALIVE_CHANNEL_LABEL) {
          keepaliveDataChannel = dataChannel
        }
      }

      override fun onRenegotiationNeeded() = Unit

      override fun onAddTrack(receiver: RtpReceiver?, mediaStreams: Array<out MediaStream>?) {
        val track = receiver?.track()
        when (track) {
          is AudioTrack -> {
            runCatching { track.setEnabled(true) }
          }
          is VideoTrack -> {
            runCatching { track.setEnabled(true) }
            scope.launch {
              remoteVideoTrack = track
              _activeCall.value = _activeCall.value?.copy(remoteVideoTrack = track)
            }
          }
        }
      }
    }

    val pc = factory.createPeerConnection(rtcConfig, observer)
      ?: throw IllegalStateException("Unable to create RTCPeerConnection")

    // High-fidelity voice audio with AEC, NS, and AGC enabled
    val audioConstraints = MediaConstraints().apply {
      mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
      mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
      mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
      mandatory.add(MediaConstraints.KeyValuePair("googHighpassFilter", "true"))
    }
    val audioSource = factory.createAudioSource(audioConstraints)
    val audioTrack = factory.createAudioTrack(LOCAL_AUDIO_TRACK_ID, audioSource).apply {
      setEnabled(true)
    }
    localAudioSource = audioSource
    localAudioTrack = audioTrack
    pc.addTrack(audioTrack, listOf(STREAM_ID))

    if (isCaller) {
      val dcInit = DataChannel.Init().apply {
        ordered = false
        maxRetransmits = 0
      }
      keepaliveDataChannel = runCatching {
        pc.createDataChannel(KEEPALIVE_CHANNEL_LABEL, dcInit)
      }.getOrNull()
    }

    if (isVideo) {
      val capturer = createCameraCapturer()
      if (capturer != null) {
        val texHelper = SurfaceTextureHelper.create("MioCaptureThread", egl.eglBaseContext)
        val videoSource = factory.createVideoSource(capturer.isScreencast)
        capturer.initialize(texHelper, appContext, videoSource.capturerObserver)
        runCatching { capturer.startCapture(VIDEO_WIDTH, VIDEO_HEIGHT, VIDEO_FPS) }
        val videoTrack = factory.createVideoTrack(LOCAL_VIDEO_TRACK_ID, videoSource).apply {
          setEnabled(true)
        }
        videoCapturer = capturer
        surfaceTextureHelper = texHelper
        localVideoSource = videoSource
        localVideoTrack = videoTrack
        pc.addTrack(videoTrack, listOf(STREAM_ID))
        _activeCall.value = _activeCall.value?.copy(localVideoTrack = videoTrack)
      }
    }

    return pc
  }

  private fun scheduleDisconnectRecovery(
    callId: String,
    reason: String,
    immediateRestart: Boolean,
  ) {
    if (isEndingCall || currentCallId != callId) return
    if (recoveryStartMs == 0L) {
      recoveryStartMs = System.currentTimeMillis()
    }
    _activeCall.value = _activeCall.value?.let { state ->
      if (!state.isReconnecting) state.copy(isReconnecting = true) else state
    }
    if (disconnectGraceJob?.isActive == true) {
      if (immediateRestart) {
        triggerIceRestart(reason)
      }
      return
    }

    disconnectGraceJob = scope.launch {
      if (!immediateRestart) {
        delay(MioConstants.CALL_ICE_RESTART_DEBOUNCE_MS)
      }
      while (isActive && !isEndingCall && currentCallId == callId) {
        val iceState = lastIceConnectionState
        if (iceState == PeerConnection.IceConnectionState.CONNECTED ||
          iceState == PeerConnection.IceConnectionState.COMPLETED
        ) {
          recoveryStartMs = 0L
          _activeCall.value = _activeCall.value?.copy(isReconnecting = false)
          break
        }
        triggerIceRestart(reason)
        delay(MioConstants.CALL_ICE_RESTART_COOLDOWN_MS)
        val elapsed = System.currentTimeMillis() - recoveryStartMs
        if (elapsed >= MioConstants.CALL_MAX_RECOVERY_WINDOW_MS) {
          Log.w(TAG, "Call recovery window exhausted ($reason); ending call")
          endCall(CallStatus.ENDED)
          break
        }
      }
    }
  }

  private fun triggerIceRestart(reason: String) {
    val callId = currentCallId ?: return
    val pc = peerConnection ?: return
    val current = _activeCall.value ?: return
    if (isEndingCall || isIceRestartInFlight) return
    val now = System.currentTimeMillis()
    if ((now - lastIceRestartAtMs) < MioConstants.CALL_ICE_RESTART_COOLDOWN_MS) return

    lastIceRestartAtMs = now
    isIceRestartInFlight = true
    _activeCall.value = current.copy(isReconnecting = true)

    scope.launch {
      try {
        Log.i(TAG, "Triggering ICE restart ($reason)")
        signaling.ensureOnline()
        val freshServers = iceServerProvider.buildIceServers()
        if (isEndingCall || currentCallId != callId || peerConnection !== pc) return@launch
        runCatching { pc.setConfiguration(buildRtcConfiguration(freshServers)) }
        runCatching { pc.restartIce() }

        if (isCurrentCaller) {
          val constraints = buildOfferConstraints(
            isVideo = current.type == CallType.VIDEO,
            iceRestart = true,
          )
          val offerSdp = pc.createOfferAwait(constraints)
          pc.setLocalDescriptionAwait(offerSdp)
          signaling.publishOffer(
            callId = callId,
            offer = SessionDescriptionSignal(
              type = offerSdp.type.canonicalForm(),
              sdp = offerSdp.description,
            ),
          )
        } else {
          // Signal caller via call status so caller creates a fresh ICE-restart offer
          signaling.updateCallStatus(callId, currentReceiverIdForCleanup, CallStatus.CONNECTING)
        }
      } catch (e: Exception) {
        Log.w(TAG, "ICE restart attempt ($reason) failed: ${e.javaClass.simpleName}")
      } finally {
        isIceRestartInFlight = false
      }
    }
  }

  private fun createCameraCapturer(): CameraVideoCapturer? {
    val enumerator = Camera2Enumerator(appContext)
    val names = enumerator.deviceNames
    val front = names.firstOrNull { enumerator.isFrontFacing(it) }
    val selected = front ?: names.firstOrNull() ?: return null
    return enumerator.createCapturer(selected, null)
  }

  private fun markPeerConnected(callId: String, pc: PeerConnection?) {
    if (isEndingCall || currentCallId != callId) return
    ringTimeoutJob?.cancel()
    connectTimeoutJob?.cancel()
    disconnectGraceJob?.cancel()
    recoveryStartMs = 0L

    val current = _activeCall.value ?: return
    val wasAlreadyConnected = wasEverConnected
    wasEverConnected = true

    val updated = current.copy(
      status = CallStatus.CONNECTED,
      isReconnecting = false,
      connectedAtMs = if (current.connectedAtMs == 0L) System.currentTimeMillis() else current.connectedAtMs,
    )
    _activeCall.value = updated
    audioController.reapplyCurrentRoute()
    MioCallForegroundService.startOrUpdate(
      context = appContext,
      peerName = updated.peerName,
      isVideo = updated.type == CallType.VIDEO && updated.isCameraEnabled,
    )
    TelecomCallBridge.markCallActive(callId, updated.type == CallType.VIDEO)
    TelecomCallBridge.setAudioRoute(callId, updated.audioRoute)
    updateProximitySensorState(updated)

    if (pc != null) {
      startConnectionStatsPolling(callId, pc)
      startKeepaliveLoop(callId, pc)
    }
    if (!wasAlreadyConnected) {
      scope.launch {
        // Disarm server-side onDisconnect once connected so screen-lock RTDB socket pauses
        // during overnight calls never falsely terminate the active WebRTC call.
        signaling.disarmDisconnectCleanup(callId, currentReceiverIdForCleanup)
        signaling.updateCallStatus(callId, currentReceiverIdForCleanup, CallStatus.CONNECTED)
      }
    } else {
      // Restore CONNECTED signaling status after an ICE restart
      scope.launch {
        signaling.updateCallStatus(callId, currentReceiverIdForCleanup, CallStatus.CONNECTED)
      }
    }
  }

  private fun startKeepaliveLoop(callId: String, pc: PeerConnection) {
    if (keepaliveJob?.isActive == true) return
    keepaliveJob = scope.launch {
      while (isActive && !isEndingCall && peerConnection === pc && currentCallId == callId) {
        delay(MioConstants.CALL_KEEPALIVE_INTERVAL_MS)
        val dc = keepaliveDataChannel
        if (dc != null && dc.state() == DataChannel.State.OPEN) {
          runCatching {
            val payload = ByteBuffer.wrap("ping".toByteArray(StandardCharsets.UTF_8))
            dc.send(DataChannel.Buffer(payload, false))
          }
        }
      }
    }
  }

  private fun startRingTimeout(callId: String, receiverId: String) {
    ringTimeoutJob?.cancel()
    ringTimeoutJob = scope.launch {
      delay(MioConstants.CALL_RING_TIMEOUT_MS)
      val current = _activeCall.value
      if (current != null && current.callId == callId && current.status == CallStatus.RINGING) {
        signaling.removeIncomingInvite(receiverId, callId)
        endCall(CallStatus.MISSED)
      }
    }
  }

  private fun startConnectTimeout(callId: String) {
    if (connectTimeoutJob?.isActive == true) return
    connectTimeoutJob = scope.launch {
      delay(MioConstants.CALL_CONNECT_TIMEOUT_MS)
      val current = _activeCall.value
      if (!isEndingCall && current != null && current.callId == callId && !wasEverConnected) {
        Log.w(TAG, "Call ICE connect timeout reached")
        _callErrorNotice.value = MioCopy.CALL_CONNECTION_FAILED
        endCall(CallStatus.ENDED)
      }
    }
  }

  private fun startConnectionStatsPolling(callId: String, pc: PeerConnection) {
    if (statsPollJob?.isActive == true) return
    statsPollJob = scope.launch {
      var lastTrafficSignature = -1L
      var stalledPolls = 0
      var sawTraffic = false

      while (isActive && !isEndingCall && peerConnection === pc && currentCallId == callId) {
        pc.getStats { report ->
          val mode = resolveConnectionMode(report.statsMap)
          val inboundBytes = report.statsMap.values
            .filter { it.type == "inbound-rtp" }
            .sumOf { (it.members["bytesReceived"] as? Number)?.toLong() ?: 0L }
          val outboundBytes = report.statsMap.values
            .filter { it.type == "outbound-rtp" }
            .sumOf { (it.members["bytesSent"] as? Number)?.toLong() ?: 0L }
          val activePair = report.statsMap.values.firstOrNull { stat ->
            stat.type == "candidate-pair" &&
              (stat.members["nominated"] == true || stat.members["state"] == "succeeded")
          }
          val pairBytes = (activePair?.members?.get("bytesReceived") as? Number)?.toLong() ?: 0L
          val pairSentBytes = (activePair?.members?.get("bytesSent") as? Number)?.toLong() ?: 0L
          val pairResponses = (activePair?.members?.get("responsesReceived") as? Number)?.toLong() ?: 0L
          val pairRequests = (activePair?.members?.get("requestsSent") as? Number)?.toLong() ?: 0L
          val trafficSignature = inboundBytes + outboundBytes + pairBytes + pairSentBytes + pairResponses + pairRequests

          scope.launch {
            if (isEndingCall || currentCallId != callId || peerConnection !== pc) return@launch
            if (mode != CallConnectionMode.UNKNOWN) {
              _activeCall.value = _activeCall.value?.let { state ->
                if (state.connectionMode != mode) state.copy(connectionMode = mode) else state
              }
            }

            if (_activeCall.value?.status == CallStatus.CONNECTED) {
              val iceHealthy = lastIceConnectionState == PeerConnection.IceConnectionState.CONNECTED ||
                lastIceConnectionState == PeerConnection.IceConnectionState.COMPLETED
              if (trafficSignature > 0L) {
                if (!sawTraffic || trafficSignature > lastTrafficSignature) {
                  sawTraffic = true
                  lastTrafficSignature = trafficSignature
                  stalledPolls = 0
                } else if (!iceHealthy) {
                  stalledPolls++
                  if (stalledPolls == STALL_RESTART_POLL_THRESHOLD) {
                    triggerIceRestart("media_stall")
                  } else if (stalledPolls >= MioConstants.CALL_MEDIA_STALL_POLLS) {
                    Log.w(TAG, "Call RTP & ICE checks stalled after recovery attempts; ending ghost call")
                    endCall(CallStatus.ENDED)
                  }
                } else {
                  // ICE is healthy (e.g. quiet/muted night call); do not kill active call
                  stalledPolls = 0
                }
              } else if (activePair == null && sawTraffic && !iceHealthy) {
                stalledPolls++
                if (stalledPolls == STALL_RESTART_POLL_THRESHOLD) {
                  triggerIceRestart("candidate_pair_lost")
                } else if (stalledPolls >= MioConstants.CALL_MEDIA_STALL_POLLS) {
                  Log.w(TAG, "Active candidate pair lost; ending ghost call")
                  endCall(CallStatus.ENDED)
                }
              }
            }
          }
        }
        delay(MioConstants.CALL_STATS_POLL_MS)
      }
    }
  }

  private fun resolveConnectionMode(statsMap: Map<String, org.webrtc.RTCStats>): CallConnectionMode {
    val activePair = statsMap.values.firstOrNull { stat ->
      stat.type == "candidate-pair" &&
        (stat.members["nominated"] == true || stat.members["state"] == "succeeded")
    } ?: return CallConnectionMode.UNKNOWN

    val localId = activePair.members["localCandidateId"] as? String
    val remoteId = activePair.members["remoteCandidateId"] as? String
    val localType = (localId?.let { statsMap[it]?.members?.get("candidateType") } as? String).orEmpty()
    val remoteType = (remoteId?.let { statsMap[it]?.members?.get("candidateType") } as? String).orEmpty()

    return if (localType == "relay" || remoteType == "relay") {
      CallConnectionMode.RELAY
    } else if (localType.isNotEmpty() || remoteType.isNotEmpty()) {
      CallConnectionMode.P2P
    } else {
      CallConnectionMode.UNKNOWN
    }
  }

  private fun ensureEglBase(): EglBase {
    return eglBase ?: EglBase.create().also { eglBase = it }
  }

  private fun ensurePeerConnectionFactory(): PeerConnectionFactory {
    peerConnectionFactory?.let { return it }
    val egl = ensureEglBase()
    PeerConnectionFactory.initialize(
      PeerConnectionFactory.InitializationOptions.builder(appContext)
        .createInitializationOptions(),
    )
    val adm = JavaAudioDeviceModule.builder(appContext)
      .setUseHardwareAcousticEchoCanceler(true)
      .setUseHardwareNoiseSuppressor(true)
      .createAudioDeviceModule()
    val factory = PeerConnectionFactory.builder()
      .setAudioDeviceModule(adm)
      .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl.eglBaseContext, true, true))
      .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext))
      .createPeerConnectionFactory()
    adm.release()
    peerConnectionFactory = factory
    return factory
  }

  private fun releaseWebRtcResources() {
    runCatching { keepaliveDataChannel?.close() }
    runCatching { keepaliveDataChannel?.dispose() }
    keepaliveDataChannel = null

    runCatching { videoCapturer?.stopCapture() }
    runCatching { videoCapturer?.dispose() }
    videoCapturer = null

    runCatching { localVideoTrack?.setEnabled(false) }
    runCatching { localVideoTrack?.dispose() }
    localVideoTrack = null

    runCatching { localVideoSource?.dispose() }
    localVideoSource = null

    runCatching { surfaceTextureHelper?.dispose() }
    surfaceTextureHelper = null

    runCatching { localAudioTrack?.setEnabled(false) }
    runCatching { localAudioTrack?.dispose() }
    localAudioTrack = null

    runCatching { localAudioSource?.dispose() }
    localAudioSource = null

    remoteVideoTrack = null

    runCatching { peerConnection?.close() }
    runCatching { peerConnection?.dispose() }
    peerConnection = null
  }

  fun dispose() {
    watchedIncomingUid = null
    incomingWatchJob?.cancel()
    endCall(CallStatus.ENDED)
    proximityController.release()
    runCatching { peerConnectionFactory?.dispose() }
    peerConnectionFactory = null
    runCatching { eglBase?.release() }
    eglBase = null
    scope.cancel()
  }

  private suspend fun PeerConnection.createOfferAwait(constraints: MediaConstraints): SessionDescription =
    suspendCancellableCoroutine { cont ->
      createOffer(
        object : SimpleSdpObserver() {
          override fun onCreateSuccess(sdp: SessionDescription?) {
            if (sdp != null && cont.isActive) cont.resume(sdp)
            else if (cont.isActive) cont.resumeWithException(IllegalStateException("Null SDP offer"))
          }
          override fun onCreateFailure(error: String?) {
            if (cont.isActive) cont.resumeWithException(IllegalStateException(error ?: "Offer failed"))
          }
        },
        constraints,
      )
    }

  private suspend fun PeerConnection.createAnswerAwait(constraints: MediaConstraints): SessionDescription =
    suspendCancellableCoroutine { cont ->
      createAnswer(
        object : SimpleSdpObserver() {
          override fun onCreateSuccess(sdp: SessionDescription?) {
            if (sdp != null && cont.isActive) cont.resume(sdp)
            else if (cont.isActive) cont.resumeWithException(IllegalStateException("Null SDP answer"))
          }
          override fun onCreateFailure(error: String?) {
            if (cont.isActive) cont.resumeWithException(IllegalStateException(error ?: "Answer failed"))
          }
        },
        constraints,
      )
    }

  private suspend fun PeerConnection.setLocalDescriptionAwait(sdp: SessionDescription) =
    suspendCancellableCoroutine { cont ->
      setLocalDescription(
        object : SimpleSdpObserver() {
          override fun onSetSuccess() {
            if (cont.isActive) cont.resume(Unit)
          }
          override fun onSetFailure(error: String?) {
            if (cont.isActive) cont.resumeWithException(IllegalStateException(error ?: "Set local SDP failed"))
          }
        },
        sdp,
      )
    }

  private suspend fun PeerConnection.setRemoteDescriptionAwait(sdp: SessionDescription) =
    suspendCancellableCoroutine { cont ->
      setRemoteDescription(
        object : SimpleSdpObserver() {
          override fun onSetSuccess() {
            if (cont.isActive) cont.resume(Unit)
          }
          override fun onSetFailure(error: String?) {
            if (cont.isActive) cont.resumeWithException(IllegalStateException(error ?: "Set remote SDP failed"))
          }
        },
        sdp,
      )
    }

  private open class SimpleSdpObserver : SdpObserver {
    override fun onCreateSuccess(sdp: SessionDescription?) = Unit
    override fun onSetSuccess() = Unit
    override fun onCreateFailure(error: String?) = Unit
    override fun onSetFailure(error: String?) = Unit
  }

  private companion object {
    const val TAG = "MioWebRtc"
    const val STREAM_ID = "mio_stream"
    const val KEEPALIVE_CHANNEL_LABEL = "mio_keepalive"
    const val LOCAL_AUDIO_TRACK_ID = "mio_audio_0"
    const val LOCAL_VIDEO_TRACK_ID = "mio_video_0"
    const val VIDEO_WIDTH = 720
    const val VIDEO_HEIGHT = 1280
    const val VIDEO_FPS = 30
    const val CLEANUP_DELAY_MS = 1_200L
    const val ICE_BACKUP_PING_INTERVAL_MS = 5_000
    const val ICE_RECEIVING_TIMEOUT_MS = 15_000
    const val STALL_RESTART_POLL_THRESHOLD = 10
  }
}
