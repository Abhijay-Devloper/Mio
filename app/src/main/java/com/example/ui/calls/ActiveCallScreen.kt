package com.example.ui.calls

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BluetoothAudio
import androidx.compose.material.icons.outlined.CallEnd
import androidx.compose.material.icons.outlined.FlipCameraAndroid
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.PhoneInTalk
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.VideocamOff
import androidx.compose.material.icons.outlined.VolumeDown
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.core.config.MioCopy
import com.example.data.model.ActiveCallUiState
import com.example.data.model.CallAudioRoute
import com.example.data.model.CallConnectionMode
import com.example.data.model.CallStatus
import com.example.data.model.CallType
import com.example.ui.theme.MioColors
import com.example.ui.theme.MioMotion
import com.example.ui.theme.MioRadii
import com.example.ui.theme.MioSpacing
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.webrtc.EglBase
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack
import kotlin.math.roundToInt

@Composable
fun ActiveCallScreen(
  callState: ActiveCallUiState,
  onToggleMic: () -> Unit,
  onToggleCamera: () -> Unit,
  onUpgradeToVideo: () -> Unit,
  onFlipCamera: () -> Unit,
  onSelectAudioRoute: (CallAudioRoute) -> Unit,
  onMinimize: () -> Unit,
  onEndCall: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler { onMinimize() }

  val uiScope = rememberCoroutineScope()
  var isAudioRouteExpanded by remember(callState.callId) { mutableStateOf(false) }

  var elapsedSec by remember(callState.callId, callState.connectedAtMs) {
    mutableLongStateOf(0L)
  }

  LaunchedEffect(callState.callId, callState.status, callState.connectedAtMs) {
    if (callState.status == CallStatus.CONNECTED && callState.connectedAtMs > 0L) {
      while (true) {
        elapsedSec = ((System.currentTimeMillis() - callState.connectedAtMs) / 1000L).coerceAtLeast(0L)
        delay(1000L)
      }
    } else {
      elapsedSec = 0L
    }
  }

  val statusLabel = when {
    callState.status == CallStatus.CONNECTED && callState.isReconnecting -> MioCopy.CALL_STATUS_RECONNECTING
    callState.status == CallStatus.CONNECTING -> if (callState.isOutgoing) MioCopy.CALL_STATUS_CALLING else MioCopy.CALL_STATUS_CONNECTING
    callState.status == CallStatus.RINGING -> if (callState.isOutgoing) MioCopy.CALL_STATUS_RINGING else MioCopy.CALL_STATUS_CONNECTING
    callState.status == CallStatus.CONNECTED -> when {
      callState.type == CallType.VIDEO && callState.isCameraEnabled -> "Camera on"
      callState.connectionMode == CallConnectionMode.RELAY -> MioCopy.CALL_STATUS_CONNECTED_RELAY
      callState.connectionMode == CallConnectionMode.P2P -> MioCopy.CALL_STATUS_CONNECTED_P2P
      else -> MioCopy.CALL_STATUS_CONNECTED
    }
    callState.status == CallStatus.ENDED -> MioCopy.CALL_STATUS_ENDED
    callState.status == CallStatus.DECLINED -> MioCopy.CALL_STATUS_DECLINED
    callState.status == CallStatus.MISSED -> MioCopy.CALL_STATUS_MISSED
    else -> MioCopy.CALL_STATUS_CONNECTING
  }

  val isVideoCall = callState.type == CallType.VIDEO
  val eglCtx = callState.eglContext

  BoxWithConstraints(
    modifier = modifier
      .fillMaxSize()
      .background(MioColors.PureBlack)
      .clickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        enabled = isAudioRouteExpanded,
      ) {
        isAudioRouteExpanded = false
      }
      .testTag("active_call_screen"),
  ) {
    val density = LocalDensity.current
    val pipWidthDp = 112.dp
    val pipHeightDp = 160.dp
    val maxWidthPx = with(density) { maxWidth.toPx() }
    val maxHeightPx = with(density) { maxHeight.toPx() }
    val pipWidthPx = with(density) { pipWidthDp.toPx() }
    val pipHeightPx = with(density) { pipHeightDp.toPx() }
    val edgeMarginPx = with(density) { MioSpacing.md.toPx() }
    val topMarginPx = with(density) { 88.dp.toPx() }
    val bottomSafePx = with(density) { 128.dp.toPx() }

    var pipOffsetX by remember(callState.callId) {
      mutableFloatStateOf((maxWidthPx - pipWidthPx - edgeMarginPx).coerceAtLeast(edgeMarginPx))
    }
    var pipOffsetY by remember(callState.callId) {
      mutableFloatStateOf(topMarginPx)
    }

    if (isVideoCall && callState.isRemoteCameraEnabled && callState.remoteVideoTrack != null && eglCtx != null) {
      WebRtcVideoSurface(
        videoTrack = callState.remoteVideoTrack,
        eglContext = eglCtx,
        mirror = false,
        zOrderMediaOverlay = false,
        modifier = Modifier.fillMaxSize(),
      )
    } else {
      VoiceOrWaitingBackdrop(
        peerName = callState.peerName,
        peerUsername = callState.peerUsername,
        peerAvatarUrl = callState.peerAvatarUrl,
        statusLabel = statusLabel,
        isConnected = callState.status == CallStatus.CONNECTED,
        elapsedSec = elapsedSec,
        connectionMode = callState.connectionMode,
      )
    }

    // Top-left minimize button so leaving the screen never ends the call
    IconButton(
      onClick = onMinimize,
      modifier = Modifier
        .align(Alignment.TopStart)
        .statusBarsPadding()
        .padding(start = MioSpacing.md, top = MioSpacing.md)
        .size(MioSpacing.minTouchTarget)
        .clip(CircleShape)
        .background(MioColors.CardSurface.copy(alpha = 0.85f))
        .testTag("call_minimize_button"),
    ) {
      Icon(
        imageVector = Icons.Outlined.KeyboardArrowDown,
        contentDescription = MioCopy.CALL_MINIMIZE_DESC,
        tint = MioColors.PrimaryText,
        modifier = Modifier.size(26.dp),
      )
    }

    // Top status pill for video calls
    if (isVideoCall) {
      Column(
        modifier = Modifier
          .align(Alignment.TopCenter)
          .statusBarsPadding()
          .padding(top = MioSpacing.md, start = MioSpacing.md, end = MioSpacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Surface(
          shape = RoundedCornerShape(MioRadii.pill),
          color = MioColors.PureBlack.copy(alpha = 0.65f),
          border = BorderStroke(1.dp, MioColors.SubtleBorder),
        ) {
          Column(
            modifier = Modifier.padding(horizontal = MioSpacing.md, vertical = MioSpacing.xs),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Text(
              text = callState.peerName,
              style = MaterialTheme.typography.titleMedium,
              color = MioColors.PrimaryText,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            val subText = if (callState.status == CallStatus.CONNECTED && callState.connectedAtMs > 0L) {
              "${formatCallDuration(elapsedSec)} · $statusLabel"
            } else {
              statusLabel
            }
            Text(
              text = subText,
              style = MaterialTheme.typography.labelMedium,
              color = if (callState.connectionMode == CallConnectionMode.RELAY) {
                MioColors.TwilightBlue
              } else {
                MioColors.RoseAccent
              },
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }

    // Draggable Picture-in-Picture (PiP) local camera preview for video calls
    if (isVideoCall && callState.isCameraEnabled && callState.localVideoTrack != null && eglCtx != null) {
      Surface(
        modifier = Modifier
          .offset { IntOffset(pipOffsetX.roundToInt(), pipOffsetY.roundToInt()) }
          .size(width = pipWidthDp, height = pipHeightDp)
          .pointerInput(maxWidthPx, maxHeightPx) {
            detectDragGestures { change, dragAmount ->
              change.consume()
              val maxX = (maxWidthPx - pipWidthPx - edgeMarginPx).coerceAtLeast(edgeMarginPx)
              val maxY = (maxHeightPx - pipHeightPx - bottomSafePx).coerceAtLeast(edgeMarginPx)
              pipOffsetX = (pipOffsetX + dragAmount.x).coerceIn(edgeMarginPx, maxX)
              pipOffsetY = (pipOffsetY + dragAmount.y).coerceIn(edgeMarginPx, maxY)
            }
          }
          .testTag("local_pip_preview"),
        shape = RoundedCornerShape(MioRadii.md),
        color = MioColors.CardSurface,
        border = BorderStroke(1.5.dp, MioColors.RoseAccent.copy(alpha = 0.65f)),
        shadowElevation = 12.dp,
      ) {
        Box(modifier = Modifier.fillMaxSize()) {
          WebRtcVideoSurface(
            videoTrack = callState.localVideoTrack,
            eglContext = eglCtx,
            mirror = callState.isUsingFrontCamera,
            zOrderMediaOverlay = true,
            modifier = Modifier.fillMaxSize(),
          )
          IconButton(
            onClick = onFlipCamera,
            modifier = Modifier
              .align(Alignment.BottomEnd)
              .padding(MioSpacing.xxs)
              .size(36.dp)
              .clip(CircleShape)
              .background(MioColors.PureBlack.copy(alpha = 0.65f))
              .testTag("pip_flip_camera_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.FlipCameraAndroid,
              contentDescription = "Flip camera",
              tint = MioColors.PrimaryText,
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }
    }

    // Bottom Call Controls Bar + Smoothly Expanding Audio Route Slider
    Column(
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .padding(horizontal = MioSpacing.md, vertical = MioSpacing.lg)
        .navigationBarsPadding(),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(MioSpacing.sm),
    ) {
      AnimatedVisibility(
        visible = isAudioRouteExpanded,
        enter = fadeIn(animationSpec = tween(durationMillis = MioMotion.fastMs)) +
          expandVertically(
            animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
            expandFrom = Alignment.Bottom,
          ),
        exit = fadeOut(animationSpec = tween(durationMillis = MioMotion.fastMs)) +
          shrinkVertically(
            animationSpec = tween(durationMillis = MioMotion.fastMs),
            shrinkTowards = Alignment.Bottom,
          ),
      ) {
        AudioRouteSliderPanel(
          activeRoute = callState.audioRoute,
          isBluetoothAvailable = callState.isBluetoothAvailable,
          bluetoothDeviceName = callState.bluetoothDeviceName,
          isVideoCall = isVideoCall,
          onSelectRoute = { route ->
            onSelectAudioRoute(route)
            uiScope.launch {
              delay(220L)
              isAudioRouteExpanded = false
            }
          },
        )
      }

      Surface(
        shape = RoundedCornerShape(MioRadii.pill),
        color = MioColors.CardSurface.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, MioColors.SubtleBorder),
        tonalElevation = 10.dp,
      ) {
        Row(
          modifier = Modifier.padding(horizontal = MioSpacing.md, vertical = MioSpacing.sm),
          horizontalArrangement = Arrangement.spacedBy(MioSpacing.sm),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          // 1. Video call's camera button (always available, upgrades to video call if on audio call)
          CallControlCircleButton(
            icon = if (isVideoCall && callState.isCameraEnabled) Icons.Outlined.Videocam else Icons.Outlined.VideocamOff,
            contentDescription = if (!isVideoCall) "Upgrade to video call" else if (callState.isCameraEnabled) "Turn camera off" else "Turn camera on",
            active = isVideoCall && callState.isCameraEnabled,
            onClick = {
              if (!isVideoCall) {
                onUpgradeToVideo()
              } else {
                onToggleCamera()
              }
            },
            tag = "call_camera_toggle_button",
          )

          // 2. Camera switch button (appears ONLY when a video call is active AND camera is enabled)
          if (isVideoCall && callState.isCameraEnabled) {
            CallControlCircleButton(
              icon = Icons.Outlined.FlipCameraAndroid,
              contentDescription = "Switch camera",
              active = false,
              enabled = true,
              onClick = onFlipCamera,
              tag = "call_flip_camera_button",
            )
          }

          // 3. Mute button
          CallControlCircleButton(
            icon = if (callState.isMicMuted) Icons.Outlined.MicOff else Icons.Outlined.Mic,
            contentDescription = if (callState.isMicMuted) "Unmute microphone" else "Mute microphone",
            active = callState.isMicMuted,
            onClick = onToggleMic,
            tag = "call_mute_button",
          )

          // 4. Speaker / Bluetooth audio route button
          val speakerButtonIcon = when (callState.audioRoute) {
            CallAudioRoute.BLUETOOTH -> Icons.Outlined.BluetoothAudio
            CallAudioRoute.SPEAKER -> Icons.Outlined.VolumeUp
            CallAudioRoute.EARPIECE -> Icons.Outlined.VolumeDown
          }
          val speakerButtonDesc = when (callState.audioRoute) {
            CallAudioRoute.BLUETOOTH -> "${MioCopy.CALL_AUDIO_BLUETOOTH}: ${MioCopy.CALL_AUDIO_OPTIONS_DESC}"
            CallAudioRoute.SPEAKER -> "${MioCopy.CALL_AUDIO_SPEAKER}: ${MioCopy.CALL_AUDIO_OPTIONS_DESC}"
            CallAudioRoute.EARPIECE -> "${MioCopy.CALL_AUDIO_EARPIECE}: ${MioCopy.CALL_AUDIO_OPTIONS_DESC}"
          }
          CallControlCircleButton(
            icon = speakerButtonIcon,
            contentDescription = speakerButtonDesc,
            active = isAudioRouteExpanded || callState.audioRoute != CallAudioRoute.EARPIECE,
            enabled = true,
            onClick = { isAudioRouteExpanded = !isAudioRouteExpanded },
            tag = "call_speaker_button",
          )

          // 5. End call button
          Surface(
            onClick = onEndCall,
            shape = CircleShape,
            color = MioColors.DangerEmber,
            modifier = Modifier
              .size(54.dp)
              .testTag("call_end_button"),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector = Icons.Outlined.CallEnd,
                contentDescription = "End call",
                tint = MioColors.PrimaryText,
                modifier = Modifier.size(24.dp),
              )
            }
          }
        }
      }
    }

    // Fallback software touch-shield if device lacks hardware PROXIMITY_SCREEN_OFF_WAKE_LOCK
    if (!callState.isHardwareProximitySupported &&
      callState.isNearEar &&
      callState.type == CallType.AUDIO &&
      callState.audioRoute == CallAudioRoute.EARPIECE
    ) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(MioColors.PureBlack)
          .pointerInput(Unit) {
            awaitPointerEventScope {
              while (true) {
                val event = awaitPointerEvent()
                event.changes.forEach { it.consume() }
              }
            }
          }
          .testTag("proximity_screen_off_shield"),
      )
    }
  }
}

@Composable
private fun AudioRouteSliderPanel(
  activeRoute: CallAudioRoute,
  isBluetoothAvailable: Boolean,
  bluetoothDeviceName: String?,
  isVideoCall: Boolean,
  onSelectRoute: (CallAudioRoute) -> Unit,
) {
  val routes = remember(isBluetoothAvailable) {
    if (isBluetoothAvailable) {
      listOf(
        CallAudioRoute.BLUETOOTH,
        CallAudioRoute.EARPIECE,
        CallAudioRoute.SPEAKER,
      )
    } else {
      listOf(
        CallAudioRoute.EARPIECE,
        CallAudioRoute.SPEAKER,
      )
    }
  }
  val selectedIndex = routes.indexOf(activeRoute).coerceAtLeast(0)

  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(MioSpacing.xs),
  ) {
    if (isBluetoothAvailable && !bluetoothDeviceName.isNullOrBlank()) {
      Surface(
        shape = RoundedCornerShape(MioRadii.pill),
        color = MioColors.CardSurface.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, MioColors.SubtleBorder),
      ) {
        Text(
          text = bluetoothDeviceName,
          style = MaterialTheme.typography.labelSmall,
          color = MioColors.RoseAccent,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.padding(horizontal = MioSpacing.sm, vertical = MioSpacing.xxs),
        )
      }
    }

    Surface(
      shape = RoundedCornerShape(MioRadii.pill),
      color = MioColors.CardSurface.copy(alpha = 0.96f),
      border = BorderStroke(1.dp, MioColors.SubtleBorder),
      tonalElevation = 12.dp,
      shadowElevation = 16.dp,
      modifier = Modifier
        .widthIn(max = 336.dp)
        .fillMaxWidth()
        .testTag("call_audio_route_slider"),
    ) {
      BoxWithConstraints(
        modifier = Modifier
          .fillMaxWidth()
          .height(56.dp)
          .padding(MioSpacing.xxs),
      ) {
        val segmentWidth = maxWidth / routes.size
        val indicatorOffset by animateDpAsState(
          targetValue = segmentWidth * selectedIndex,
          animationSpec = spring(dampingRatio = 0.78f, stiffness = 460f),
          label = "audio_route_thumb_offset",
        )

        Box(
          modifier = Modifier
            .offset(x = indicatorOffset)
            .width(segmentWidth)
            .fillMaxHeight()
            .clip(RoundedCornerShape(MioRadii.pill))
            .background(MioColors.RoseAccent),
        )

        Row(
          modifier = Modifier.fillMaxSize(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (isBluetoothAvailable) {
            AudioRouteSliderOption(
              icon = Icons.Outlined.BluetoothAudio,
              label = MioCopy.CALL_AUDIO_BLUETOOTH,
              contentDescription = MioCopy.CALL_AUDIO_SWITCH_BLUETOOTH,
              selected = activeRoute == CallAudioRoute.BLUETOOTH,
              enabled = true,
              tag = "audio_route_bluetooth",
              onClick = { onSelectRoute(CallAudioRoute.BLUETOOTH) },
              modifier = Modifier.weight(1f),
            )
          }
          AudioRouteSliderOption(
            icon = Icons.Outlined.PhoneInTalk,
            label = MioCopy.CALL_AUDIO_EARPIECE,
            contentDescription = if (isVideoCall) {
              MioCopy.CALL_SPEAKER_LOCKED_VIDEO
            } else {
              MioCopy.CALL_AUDIO_SWITCH_EARPIECE
            },
            selected = activeRoute == CallAudioRoute.EARPIECE,
            enabled = !isVideoCall,
            tag = "audio_route_earpiece",
            onClick = { onSelectRoute(CallAudioRoute.EARPIECE) },
            modifier = Modifier.weight(1f),
          )
          AudioRouteSliderOption(
            icon = Icons.Outlined.VolumeUp,
            label = MioCopy.CALL_AUDIO_SPEAKER,
            contentDescription = MioCopy.CALL_AUDIO_SWITCH_SPEAKER,
            selected = activeRoute == CallAudioRoute.SPEAKER,
            enabled = true,
            tag = "audio_route_speaker",
            onClick = { onSelectRoute(CallAudioRoute.SPEAKER) },
            modifier = Modifier.weight(1f),
          )
        }
      }
    }
  }
}

@Composable
private fun AudioRouteSliderOption(
  icon: ImageVector,
  label: String,
  contentDescription: String,
  selected: Boolean,
  enabled: Boolean,
  tag: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val contentColor by animateColorAsState(
    targetValue = when {
      selected -> MioColors.PureBlack
      !enabled -> MioColors.MutedText.copy(alpha = 0.4f)
      else -> MioColors.PrimaryText
    },
    animationSpec = tween(durationMillis = MioMotion.fastMs),
    label = "audio_route_option_tint",
  )

  Row(
    modifier = modifier
      .fillMaxHeight()
      .clip(RoundedCornerShape(MioRadii.pill))
      .clickable(
        enabled = enabled,
        role = Role.RadioButton,
        onClickLabel = contentDescription,
        onClick = onClick,
      )
      .alpha(if (enabled || selected) 1f else 0.5f)
      .padding(horizontal = MioSpacing.xs)
      .testTag(tag),
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = contentDescription,
      tint = contentColor,
      modifier = Modifier.size(18.dp),
    )
    Spacer(Modifier.width(MioSpacing.xxs))
    Text(
      text = label,
      style = MaterialTheme.typography.labelMedium,
      fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
      color = contentColor,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun VoiceOrWaitingBackdrop(
  peerName: String,
  peerUsername: String,
  peerAvatarUrl: String,
  statusLabel: String,
  isConnected: Boolean,
  elapsedSec: Long,
  connectionMode: CallConnectionMode,
) {
  val pulseTransition = rememberInfiniteTransition(label = "voice_call_pulse")
  val haloScale by pulseTransition.animateFloat(
    initialValue = 1f,
    targetValue = 1.18f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 1400),
      repeatMode = RepeatMode.Reverse,
    ),
    label = "halo_scale",
  )

  val avatarSize by animateDpAsState(
    targetValue = if (isConnected) 128.dp else 96.dp,
    animationSpec = spring(dampingRatio = 0.75f, stiffness = 300f),
    label = "avatar_size_animation",
  )

  Column(
    modifier = Modifier
      .fillMaxSize()
      .padding(horizontal = MioSpacing.lg),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(MioSpacing.md, Alignment.CenterVertically),
  ) {
    Box(contentAlignment = Alignment.Center) {
      Box(
        modifier = Modifier
          .size(avatarSize + 36.dp)
          .scale(if (isConnected) 1.04f else haloScale)
          .clip(CircleShape)
          .background(MioColors.RoseAccent.copy(alpha = 0.16f)),
      )
      Box(
        modifier = Modifier
          .size(avatarSize)
          .clip(CircleShape)
          .background(MioColors.RoseAccent),
        contentAlignment = Alignment.Center,
      ) {
        if (peerAvatarUrl.isNotBlank()) {
          coil.compose.AsyncImage(
            model = com.example.ui.components.rememberCachedAvatarRequest(
              url = peerAvatarUrl,
              sizeDp = 128.dp,
            ),
            contentDescription = peerName,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        } else {
          Text(
            text = peerName.take(1).uppercase(),
            style = MaterialTheme.typography.headlineLarge,
            color = MioColors.PureBlack,
            fontWeight = FontWeight.Bold,
          )
        }
      }
    }

    Spacer(Modifier.height(MioSpacing.sm))

    Text(
      text = peerName,
      style = MaterialTheme.typography.headlineMedium,
      color = MioColors.PrimaryText,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    if (peerUsername.isNotBlank()) {
      Spacer(Modifier.height(MioSpacing.xxs))
      Text(
        text = "@$peerUsername",
        style = MaterialTheme.typography.bodyMedium,
        color = MioColors.MutedText,
      )
    }

    Spacer(Modifier.height(MioSpacing.sm))

    if (isConnected) {
      Text(
        text = formatCallDuration(elapsedSec),
        style = MaterialTheme.typography.headlineSmall,
        color = MioColors.PrimaryText,
        modifier = Modifier.testTag("call_duration_timer"),
      )
      Spacer(Modifier.height(MioSpacing.xs))
    }

    Surface(
      shape = RoundedCornerShape(MioRadii.pill),
      color = MioColors.CardSurface,
      border = BorderStroke(
        1.dp,
        if (connectionMode == CallConnectionMode.RELAY) {
          MioColors.TwilightBlue.copy(alpha = 0.6f)
        } else {
          MioColors.RoseAccent.copy(alpha = 0.45f)
        },
      ),
    ) {
      Text(
        text = statusLabel,
        style = MaterialTheme.typography.labelLarge,
        color = when {
          connectionMode == CallConnectionMode.RELAY -> MioColors.TwilightBlue
          isConnected -> MioColors.OnlineGreen
          else -> MioColors.RoseAccent
        },
        modifier = Modifier
          .padding(horizontal = MioSpacing.md, vertical = MioSpacing.xs)
          .testTag("call_status_badge"),
      )
    }
  }
}

@Composable
private fun CallControlCircleButton(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  contentDescription: String,
  active: Boolean,
  enabled: Boolean = true,
  onClick: () -> Unit,
  tag: String,
) {
  Surface(
    onClick = onClick,
    enabled = enabled,
    shape = CircleShape,
    color = when {
      active && !enabled -> MioColors.RoseAccent.copy(alpha = 0.72f)
      active -> MioColors.RoseAccent
      else -> MioColors.ReceivedBubble
    },
    modifier = Modifier
      .size(50.dp)
      .testTag(tag),
  ) {
    Box(contentAlignment = Alignment.Center) {
      Icon(
        imageVector = icon,
        contentDescription = contentDescription,
        tint = when {
          active -> MioColors.PureBlack
          !enabled -> MioColors.MutedText.copy(alpha = 0.4f)
          else -> MioColors.PrimaryText
        },
        modifier = Modifier.size(22.dp),
      )
    }
  }
}

@Composable
private fun WebRtcVideoSurface(
  videoTrack: VideoTrack?,
  eglContext: EglBase.Context,
  mirror: Boolean,
  zOrderMediaOverlay: Boolean,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val renderer = remember(eglContext, zOrderMediaOverlay) {
    SurfaceViewRenderer(context).apply {
      runCatching {
        init(eglContext, null)
        setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
        setEnableHardwareScaler(true)
        setZOrderMediaOverlay(zOrderMediaOverlay)
      }
    }
  }

  LaunchedEffect(renderer, mirror) {
    runCatching { renderer.setMirror(mirror) }
  }

  DisposableEffect(renderer, videoTrack) {
    if (videoTrack != null) {
      runCatching { videoTrack.addSink(renderer) }
    }
    onDispose {
      if (videoTrack != null) {
        runCatching { videoTrack.removeSink(renderer) }
      }
    }
  }

  DisposableEffect(renderer) {
    onDispose {
      runCatching { renderer.release() }
    }
  }

  AndroidView(
    factory = { renderer },
    modifier = modifier,
  )
}

private fun formatCallDuration(totalSeconds: Long): String {
  val mins = totalSeconds / 60L
  val secs = totalSeconds % 60L
  return String.format("%02d:%02d", mins, secs)
}
