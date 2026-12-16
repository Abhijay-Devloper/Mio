package com.example.data.model

import org.webrtc.EglBase
import org.webrtc.VideoTrack

enum class CallType(val wire: String) {
  AUDIO("audio"),
  VIDEO("video");

  companion object {
    fun fromWire(raw: String?): CallType =
      entries.firstOrNull { it.wire == raw } ?: AUDIO
  }
}

enum class CallStatus(val wire: String) {
  CONNECTING("connecting"),
  RINGING("ringing"),
  CONNECTED("connected"),
  ENDED("ended"),
  DECLINED("declined"),
  MISSED("missed");

  val isTerminal: Boolean
    get() = this == ENDED || this == DECLINED || this == MISSED

  companion object {
    fun fromWire(raw: String?): CallStatus =
      entries.firstOrNull { it.wire == raw } ?: RINGING
  }
}

enum class CallTransport {
  RTDB,
  FIRESTORE,
}

enum class CallConnectionMode {
  UNKNOWN,
  P2P,
  RELAY,
}

enum class CallAudioRoute {
  EARPIECE,
  SPEAKER,
  BLUETOOTH,
}

data class SessionDescriptionSignal(
  val type: String = "",
  val sdp: String = "",
)

data class IceCandidateSignal(
  val id: String = "",
  val sdpMid: String = "",
  val sdpMLineIndex: Int = 0,
  val candidate: String = "",
)

data class IncomingCallInvite(
  val callId: String,
  val chatId: String,
  val callerId: String,
  val callerName: String,
  val callerUsername: String,
  val callerAvatarUrl: String = "",
  val type: CallType,
  val status: CallStatus,
  val createdAtMs: Long,
  val transport: CallTransport = CallTransport.RTDB,
)

data class CallSessionSnapshot(
  val callId: String,
  val callerId: String,
  val receiverId: String,
  val sessionId: String = "",
  val callerAvatarUrl: String = "",
  val receiverAvatarUrl: String = "",
  val type: CallType,
  val status: CallStatus,
  val offer: SessionDescriptionSignal?,
  val answer: SessionDescriptionSignal?,
  val isCallerCameraEnabled: Boolean = true,
  val isReceiverCameraEnabled: Boolean = true,
)

data class ActiveCallUiState(
  val callId: String,
  val sessionId: String = "",
  val chatId: String,
  val peerUid: String,
  val peerName: String,
  val peerUsername: String,
  val peerAvatarUrl: String = "",
  val isOutgoing: Boolean,
  val type: CallType,
  val status: CallStatus,
  val connectionMode: CallConnectionMode = CallConnectionMode.UNKNOWN,
  val connectedAtMs: Long = 0L,
  val isMicMuted: Boolean = false,
  val isCameraEnabled: Boolean = false,
  val isRemoteCameraEnabled: Boolean = true,
  val isSpeakerOn: Boolean = false,
  val audioRoute: CallAudioRoute = CallAudioRoute.EARPIECE,
  val isBluetoothAvailable: Boolean = false,
  val bluetoothDeviceName: String? = null,
  val isNearEar: Boolean = false,
  val isHardwareProximitySupported: Boolean = true,
  val isReconnecting: Boolean = false,
  val isUsingFrontCamera: Boolean = true,
  val errorMessage: String? = null,
  val eglContext: EglBase.Context? = null,
  val localVideoTrack: VideoTrack? = null,
  val remoteVideoTrack: VideoTrack? = null,
)

data class CallErrorNotice(
  val callType: CallType,
  val message: String,
)

enum class CallSocketHealth {
  CONNECTED,
  PROBING,
  DEAD_OR_OFFLINE,
  RECONNECTING,
}

enum class CallSignalKind(val wire: String) {
  OFFER("offer"),
  ICE_RESTART_OFFER("ice_restart_offer"),
  ICE_RESTART_REQUEST("ice_restart_request"),
  ANSWER("answer"),
  ICE_CANDIDATE("ice_candidate"),
  CALL_STATUS("call_status"),
  CAMERA_STATE("camera_state"),
  SESSION_RESUME("session_resume");

  val isFcmDeliverable: Boolean
    get() = this == ICE_RESTART_OFFER ||
      this == ICE_RESTART_REQUEST ||
      this == ANSWER ||
      this == ICE_CANDIDATE ||
      this == CALL_STATUS ||
      this == SESSION_RESUME

  companion object {
    fun fromWire(raw: String?): CallSignalKind? =
      entries.firstOrNull { it.wire == raw }
  }
}

data class CallSessionResumeHandshake(
  val uid: String,
  val callId: String,
  val sessionId: String,
  val role: String,
  val seq: Long = 0L,
  val resumedAtMs: Long = System.currentTimeMillis(),
)

data class OutboundSignalingMessage(
  val seq: Long,
  val callId: String,
  val sessionId: String,
  val kind: CallSignalKind,
  val isCriticalForFcm: Boolean,
  val offer: SessionDescriptionSignal? = null,
  val answer: SessionDescriptionSignal? = null,
  val candidate: IceCandidateSignal? = null,
  val isFromCaller: Boolean = false,
  val receiverId: String? = null,
  val callStatus: CallStatus? = null,
  val cameraEnabled: Boolean? = null,
)

data class IncomingCallSignalPush(
  val callId: String,
  val sessionId: String,
  val chatId: String,
  val senderUid: String,
  val signalKind: CallSignalKind,
  val sdpType: String = "",
  val sdp: String = "",
  val sdpOmitted: Boolean = false,
  val sdpMid: String = "",
  val sdpMLineIndex: Int = 0,
  val candidate: String = "",
  val callStatus: CallStatus? = null,
  val transport: CallTransport = CallTransport.RTDB,
  val seq: Long = 0L,
)

