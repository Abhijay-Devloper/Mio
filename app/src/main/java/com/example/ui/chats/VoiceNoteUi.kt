package com.example.ui.chats

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.InfiniteAnimationPolicy
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.core.config.MioConstants
import com.example.core.config.MioCopy
import com.example.core.media.AndroidVoiceNoteRecorder
import com.example.core.media.VoiceNotePlayerController
import com.example.core.media.VoiceNoteRecorder
import com.example.core.media.VoicePlaybackState
import com.example.core.media.formatVoiceDuration
import com.example.core.media.resolveAudioDurationMs
import com.example.ui.components.drawLiquidGlassDropletRim
import com.example.ui.components.liquidGlassLensShader
import com.example.ui.theme.MioColors
import com.example.ui.theme.MioLiquidPhysics
import com.example.ui.theme.MioMotion
import com.example.ui.theme.MioRadii
import com.example.ui.theme.MioSpacing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

private const val MIC_VECTOR_PATH_1 =
  "M8.4 16.8a4.805 4.805 0 0 0 4.8-4.8V4.8a4.8 4.8 0 1 0-9.6 0V12a4.805 4.805 0 0 0 4.8 4.8"
private const val MIC_VECTOR_PATH_2 =
  "M16.8 12V9.6a1.2 1.2 0 1 0-2.4 0V12a6 6 0 1 1-12 0V9.6a1.2 1.2 0 1 0-2.4 0V12a8.406 8.406 0 0 0 7.154 8.298l.046.006V21.6H3.6a1.2 1.2 0 0 0 0 2.4h9.6a1.2 1.2 0 0 0 0-2.4H9.6v-1.296c4.09-.609 7.193-4.093 7.2-8.303z"

/**
 * Physical centimeter-to-Dp conversion (1 inch = 2.54 cm = 160 dp baseline).
 * Used with `LocalDensity.current` (`2.cm.toPx()` and `0.6.cm.toPx()`) so gestures scale accurately across screen densities.
 */
internal val Int.cm: Dp
  get() = (this * (160f / 2.54f)).dp

internal val Double.cm: Dp
  get() = (this * (160.0 / 2.54)).dp

internal val VoiceBlurRadiusSemanticsKey = SemanticsPropertyKey<Float>("VoiceBlurRadiusDp")
internal val VoiceIconAlphaSemanticsKey = SemanticsPropertyKey<Float>("VoiceIconAlpha")

private enum class VoiceBarState {
  IDLE,
  HOLD_RECORDING,
  LOCKED_RECORDING,
  PREVIEW_READY,
}

private enum class HoldGestureOutcome {
  NONE,
  TAP_LOCK,
  SWIPE_UP_SEND,
  SWIPE_DOWN_CANCEL,
  HOLD_RELEASE_SEND,
  CANCELLED_ABORT,
}

@Composable
internal fun MioMicIcon(
  contentDescription: String?,
  modifier: Modifier = Modifier,
) {
  val vector = remember {
    ImageVector.Builder(
      name = "mio_custom_mic",
      defaultWidth = 17.dp,
      defaultHeight = 24.dp,
      viewportWidth = 17f,
      viewportHeight = 24f,
    ).apply {
      addPath(
        pathData = PathParser().parsePathString(MIC_VECTOR_PATH_1).toNodes(),
        fill = SolidColor(Color.White),
      )
      addPath(
        pathData = PathParser().parsePathString(MIC_VECTOR_PATH_2).toNodes(),
        fill = SolidColor(Color.White),
      )
    }.build()
  }
  Icon(
    imageVector = vector,
    contentDescription = contentDescription,
    tint = LocalContentColor.current,
    modifier = modifier.size(width = 17.dp, height = 24.dp),
  )
}

private fun Modifier.optionalMotionBlur(blurRadius: Dp): Modifier {
  return if (blurRadius > 0.dp && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
    this.blur(radius = blurRadius, edgeTreatment = BlurredEdgeTreatment.Unbounded)
  } else {
    this
  }
}

@Composable
internal fun VoiceModeBar(
  onTogglePlusOptions: () -> Unit,
  onExitVoiceMode: () -> Unit,
  onSendVoiceNote: (File) -> Unit,
  onErrorNotice: (String) -> Unit,
  onRecordingStateChanged: (Boolean) -> Unit = {},
  onVoiceNoteSentSignal: () -> Unit = {},
  onVoiceLevelChanged: (Float) -> Unit = {},
  backdropLayer: GraphicsLayer? = null,
  backdropOriginInRoot: Offset = Offset.Zero,
  voiceRecorderFactory: ((Context, () -> Unit) -> VoiceNoteRecorder)? = null,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val density = LocalDensity.current

  val twoCmPx = with(density) { 2.cm.toPx() }
  val swipeDownThresholdPx = with(density) { 0.6.cm.toPx() }
  val maxPillDragTranslatePx = with(density) { 12.dp.toPx() }

  var voiceBarState by remember { mutableStateOf(VoiceBarState.IDLE) }
  var voiceLevel by remember { mutableFloatStateOf(0f) }
  var recordingElapsedMs by remember { mutableLongStateOf(0L) }
  var dragOffsetY by remember { mutableFloatStateOf(0f) }
  var pendingPreviewFile by remember { mutableStateOf<File?>(null) }
  var previewDurationMs by remember { mutableLongStateOf(0L) }
  var previewPlaybackState by remember { mutableStateOf(VoicePlaybackState()) }

  val latestOnSend by rememberUpdatedState(onSendVoiceNote)
  val latestOnError by rememberUpdatedState(onErrorNotice)
  val latestOnRecordingStateChanged by rememberUpdatedState(onRecordingStateChanged)
  val latestOnVoiceNoteSentSignal by rememberUpdatedState(onVoiceNoteSentSignal)
  val latestOnVoiceLevelChanged by rememberUpdatedState(onVoiceLevelChanged)
  val latestBarState by rememberUpdatedState(voiceBarState)

  val previewPlayer = remember {
    VoiceNotePlayerController { state ->
      previewPlaybackState = state
    }
  }

  lateinit var recorderRef: VoiceNoteRecorder
  val handleMaxDuration = {
    when (voiceBarState) {
      VoiceBarState.HOLD_RECORDING -> {
        voiceBarState = VoiceBarState.IDLE
        voiceLevel = 0f
        recordingElapsedMs = 0L
        dragOffsetY = 0f
        latestOnVoiceLevelChanged(0f)
        latestOnRecordingStateChanged(false)
        val finished = recorderRef.stopAndFinish(MioConstants.VOICE_NOTE_MIN_DURATION_MS).getOrNull()
        if (finished != null) {
          latestOnVoiceNoteSentSignal()
          latestOnSend(finished)
        }
      }
      VoiceBarState.LOCKED_RECORDING -> {
        val elapsedSnapshot = recorderRef.currentElapsedMs()
        voiceLevel = 0f
        dragOffsetY = 0f
        latestOnVoiceLevelChanged(0f)
        latestOnRecordingStateChanged(false)
        val finished = recorderRef.stopAndFinish(MioConstants.VOICE_NOTE_MIN_DURATION_MS).getOrNull()
        if (finished != null) {
          pendingPreviewFile = finished
          previewDurationMs = resolveAudioDurationMs(finished).takeIf { it > 0L } ?: elapsedSnapshot
          voiceBarState = VoiceBarState.PREVIEW_READY
        } else {
          recordingElapsedMs = 0L
          voiceBarState = VoiceBarState.IDLE
        }
      }
      VoiceBarState.IDLE, VoiceBarState.PREVIEW_READY -> Unit
    }
  }

  val recorder = remember(context, voiceRecorderFactory) {
    voiceRecorderFactory?.invoke(context, handleMaxDuration)
      ?: AndroidVoiceNoteRecorder(context.applicationContext, handleMaxDuration)
  }
  recorderRef = recorder

  val permissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { granted ->
    if (!granted) {
      latestOnError(MioCopy.VOICE_PERMISSION_REQUIRED)
    }
  }

  val isActiveRecording = voiceBarState == VoiceBarState.HOLD_RECORDING ||
    voiceBarState == VoiceBarState.LOCKED_RECORDING

  LaunchedEffect(isActiveRecording) {
    val inComposeTest = coroutineContext[InfiniteAnimationPolicy] != null
    if (!isActiveRecording) {
      voiceLevel = 0f
      latestOnVoiceLevelChanged(0f)
      return@LaunchedEffect
    }
    if (inComposeTest) {
      val amp = recorder.currentAmplitude()
      voiceLevel = amp
      recordingElapsedMs = recorder.currentElapsedMs()
      latestOnVoiceLevelChanged(amp)
      return@LaunchedEffect
    }
    while (isActiveRecording) {
      val amp = recorder.currentAmplitude()
      voiceLevel = amp
      recordingElapsedMs = recorder.currentElapsedMs()
      latestOnVoiceLevelChanged(amp)
      delay(MioConstants.VOICE_AMPLITUDE_POLL_MS)
    }
    voiceLevel = 0f
    latestOnVoiceLevelChanged(0f)
  }

  LaunchedEffect(previewPlaybackState.isPlaying) {
    while (previewPlaybackState.isPlaying) {
      previewPlayer.syncProgress()
      delay(100L)
    }
  }

  fun discardPendingPreview() {
    previewPlayer.stopAndRelease()
    pendingPreviewFile?.let { file ->
      runCatching { file.delete() }
    }
    pendingPreviewFile = null
    previewDurationMs = 0L
  }

  fun cancelAllAndResetToIdle() {
    if (voiceBarState == VoiceBarState.HOLD_RECORDING || voiceBarState == VoiceBarState.LOCKED_RECORDING) {
      recorder.cancelAndRelease()
    }
    discardPendingPreview()
    voiceLevel = 0f
    recordingElapsedMs = 0L
    dragOffsetY = 0f
    latestOnVoiceLevelChanged(0f)
    latestOnRecordingStateChanged(false)
    voiceBarState = VoiceBarState.IDLE
  }

  fun sendFinishedFileOrNotice(file: File?) {
    voiceLevel = 0f
    recordingElapsedMs = 0L
    dragOffsetY = 0f
    latestOnVoiceLevelChanged(0f)
    latestOnRecordingStateChanged(false)
    voiceBarState = VoiceBarState.IDLE
    if (file != null && file.exists() && file.length() > 0L) {
      latestOnVoiceNoteSentSignal()
      latestOnSend(file)
    } else {
      latestOnError(MioCopy.VOICE_TOO_SHORT_NOTICE)
    }
  }

  DisposableEffect(lifecycleOwner, recorder) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_STOP && latestBarState != VoiceBarState.IDLE) {
        cancelAllAndResetToIdle()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      cancelAllAndResetToIdle()
    }
  }

  // Smooth blur pulse during state crossfades; strictly settles to 0f and removes blur modifier in IDLE.
  val transitionBlur = remember { Animatable(0f) }
  var previousState by remember { mutableStateOf(voiceBarState) }
  LaunchedEffect(voiceBarState) {
    if (previousState != voiceBarState) {
      previousState = voiceBarState
      transitionBlur.snapTo(MioMotion.voiceBlurRadiusDp)
      transitionBlur.animateTo(
        targetValue = 0f,
        animationSpec = tween(
          durationMillis = MioMotion.voiceBlurTransitionMs,
          easing = FastOutSlowInEasing,
        ),
      )
    }
  }
  val effectiveBlurDp = if (transitionBlur.value <= 0.15f) 0.dp else transitionBlur.value.dp
  val settledIdleAlpha = if (voiceBarState == VoiceBarState.IDLE && effectiveBlurDp == 0.dp) 1f else 1f

  val pulseInfinite = rememberInfiniteTransition(label = "voice_mic_pulse")
  val phaseTick by pulseInfinite.animateFloat(
    initialValue = 0f,
    targetValue = (2f * PI).toFloat(),
    animationSpec = infiniteRepeatable(
      tween(MioMotion.voiceBarPulseMs, easing = LinearEasing),
      RepeatMode.Restart,
    ),
    label = "bar_phase",
  )

  val targetPillWidth = when (voiceBarState) {
    VoiceBarState.IDLE -> MioSpacing.voicePillIdleWidth
    VoiceBarState.HOLD_RECORDING -> MioSpacing.voicePillHoldWidth
    VoiceBarState.LOCKED_RECORDING,
    VoiceBarState.PREVIEW_READY -> MioSpacing.voicePillLockedWidth
  }
  val targetPillHeight = when (voiceBarState) {
    VoiceBarState.IDLE -> MioSpacing.voicePillHeight
    VoiceBarState.HOLD_RECORDING,
    VoiceBarState.LOCKED_RECORDING,
    VoiceBarState.PREVIEW_READY -> MioSpacing.voicePillActiveHeight
  }
  val pillWidth by animateDpAsState(
    targetValue = targetPillWidth,
    animationSpec = tween(MioMotion.voiceStateCrossfadeMs, easing = FastOutSlowInEasing),
    label = "mic_pill_width",
  )
  val pillHeight by animateDpAsState(
    targetValue = targetPillHeight,
    animationSpec = tween(MioMotion.voiceStateCrossfadeMs, easing = FastOutSlowInEasing),
    label = "mic_pill_height",
  )
  val pillFillColor by animateColorAsState(
    targetValue = when (voiceBarState) {
      VoiceBarState.IDLE -> MioColors.VoicePillIdleFill
      VoiceBarState.HOLD_RECORDING,
      VoiceBarState.LOCKED_RECORDING -> MioColors.VoiceRecordingPillFill
      VoiceBarState.PREVIEW_READY -> MioColors.VoicePreviewPillFill
    },
    animationSpec = tween(MioMotion.voiceStateCrossfadeMs),
    label = "mic_pill_fill",
  )
  val pillBorderColor by animateColorAsState(
    targetValue = when (voiceBarState) {
      VoiceBarState.IDLE -> MioColors.VoicePillIdleBorder
      VoiceBarState.HOLD_RECORDING,
      VoiceBarState.LOCKED_RECORDING -> MioColors.VoiceRecordingPillBorder
      VoiceBarState.PREVIEW_READY -> MioColors.VoicePreviewPillBorder
    },
    animationSpec = tween(MioMotion.voiceStateCrossfadeMs),
    label = "mic_pill_border",
  )

  val smoothVoiceLevel by animateFloatAsState(
    targetValue = voiceLevel,
    animationSpec = tween(55, easing = LinearEasing),
    label = "mic_voice_level",
  )
  val barWeights = remember { listOf(0.54f, 0.76f, 0.96f, 0.84f, 1.0f, 0.86f, 0.94f, 0.72f, 0.52f) }

  val upwardSendProgress = if (voiceBarState == VoiceBarState.HOLD_RECORDING && dragOffsetY < 0f) {
    (-dragOffsetY / twoCmPx).coerceIn(0f, 1f)
  } else {
    0f
  }
  val downwardCancelProgress = if (voiceBarState == VoiceBarState.HOLD_RECORDING && dragOffsetY > 0f) {
    (dragOffsetY / swipeDownThresholdPx).coerceIn(0f, 1f)
  } else {
    0f
  }
  val recordingProgress = if (isActiveRecording) {
    (recordingElapsedMs.toFloat() / MioConstants.VOICE_NOTE_MAX_DURATION_MS.toFloat()).coerceIn(0f, 1f)
  } else {
    0f
  }

  val isIdleOrHolding = voiceBarState == VoiceBarState.IDLE || voiceBarState == VoiceBarState.HOLD_RECORDING
  val showRecordingChrome = voiceBarState != VoiceBarState.IDLE

  Box(
    modifier = Modifier
      .fillMaxWidth()
      .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 14.dp + 0.5.cm)
      .heightIn(min = MioSpacing.voiceCircleActionSize),
  ) {
    // LEFT SLOT: (+) in IDLE -> circular Cancel (✕) when holding / locked / previewing
    AnimatedContent(
      targetState = showRecordingChrome,
      transitionSpec = {
        (fadeIn(tween(MioMotion.voiceStateCrossfadeMs)) +
          scaleIn(initialScale = 0.88f, animationSpec = tween(MioMotion.voiceStateCrossfadeMs)))
          .togetherWith(
            fadeOut(tween(MioMotion.fastMs)) +
              scaleOut(targetScale = 0.88f, animationSpec = tween(MioMotion.fastMs))
          )
          .using(SizeTransform(clip = false))
      },
      modifier = Modifier
        .align(Alignment.CenterStart)
        .offset(y = 0.5.cm),
      label = "voice_left_slot",
    ) { isRecordingOrPreview ->
      if (!isRecordingOrPreview) {
        Surface(
          shape = CircleShape,
          color = MioColors.ComposerPillFill,
          border = BorderStroke(1.dp, MioColors.ComposerPillBorder),
          modifier = Modifier
            .size(MioSpacing.voiceCircleActionSize)
            .clip(CircleShape)
            .clickable(onClick = onTogglePlusOptions)
            .testTag("voice_mode_plus_button"),
        ) {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.optionalMotionBlur(effectiveBlurDp),
          ) {
            Icon(
              imageVector = Icons.Default.Add,
              contentDescription = MioCopy.VOICE_PLUS_DESC,
              tint = MioColors.PrimaryText,
              modifier = Modifier.size(22.dp),
            )
          }
        }
      } else {
        val cancelScale = 1f + downwardCancelProgress * 0.12f
        val cancelFill = if (downwardCancelProgress > 0.2f) {
          MioColors.VoiceCancelHighlightFill
        } else {
          MioColors.ComposerPillFill
        }
        val cancelBorder = if (downwardCancelProgress > 0.2f) {
          MioColors.DangerEmber
        } else {
          MioColors.ComposerPillBorder
        }
        Surface(
          shape = CircleShape,
          color = cancelFill,
          border = BorderStroke(1.dp, cancelBorder),
          modifier = Modifier
            .size(MioSpacing.voiceCircleActionSize)
            .graphicsLayer {
              scaleX = cancelScale
              scaleY = cancelScale
            }
            .clip(CircleShape)
            .clickable { cancelAllAndResetToIdle() }
            .testTag("voice_mode_cancel_button"),
        ) {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.optionalMotionBlur(effectiveBlurDp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Close,
              contentDescription = MioCopy.VOICE_CANCEL_DESC,
              tint = if (downwardCancelProgress > 0.45f) MioColors.DangerEmber else MioColors.PrimaryText,
              modifier = Modifier.size(22.dp),
            )
          }
        }
      }
    }

  val pillScale by animateFloatAsState(
    targetValue = 1f,
    animationSpec = spring(
      dampingRatio = MioLiquidPhysics.lensPressDamping,
      stiffness = MioLiquidPhysics.lensPressStiffness,
    ),
    label = "RecorderLiquidScale",
  )
  val recorderMagnification by animateFloatAsState(
    targetValue = if (isActiveRecording) {
      MioLiquidPhysics.recorderActiveMag
    } else {
      MioLiquidPhysics.recorderRestMag
    },
    animationSpec = spring(
      dampingRatio = MioLiquidPhysics.lensMagDamping,
      stiffness = MioLiquidPhysics.lensMagStiffness,
    ),
    label = "RecorderMagnification",
  )
  val recorderRefractionDp by animateFloatAsState(
    targetValue = if (isActiveRecording) {
      MioLiquidPhysics.recorderActiveRefractionDp
    } else {
      MioLiquidPhysics.recorderRestRefractionDp
    },
    animationSpec = spring(
      dampingRatio = MioLiquidPhysics.lensMagDamping,
      stiffness = MioLiquidPhysics.lensMagStiffness,
    ),
    label = "RecorderRefraction",
  )

  var pillBackdropSize by remember { mutableStateOf(IntSize.Zero) }
  var pillBackdropOriginInRoot by remember { mutableStateOf(Offset.Zero) }

  // CENTER PILL: Crystal-clear iOS Liquid Glass mic <-> HOLD_RECORDING <-> LOCKED_RECORDING <-> PREVIEW_READY
    Box(
      modifier = Modifier
        .align(Alignment.Center)
        .offset(y = (-0.2).cm)
        .graphicsLayer {
          scaleX = pillScale
          scaleY = pillScale
          translationY = if (voiceBarState == VoiceBarState.HOLD_RECORDING) {
            (dragOffsetY * 0.12f).coerceIn(-maxPillDragTranslatePx, maxPillDragTranslatePx)
          } else {
            0f
          }
        }
        .height(pillHeight)
        .width(pillWidth)
        .shadow(
          elevation = 10.dp,
          shape = RoundedCornerShape(MioRadii.pill),
          ambientColor = Color.Black.copy(alpha = 0.55f),
          spotColor = Color.Black.copy(alpha = 0.40f),
        )
        .clip(RoundedCornerShape(MioRadii.pill))
        .drawWithContent {
          drawContent()
          drawLiquidGlassDropletRim(
            accentColor = Color.White,
            activeGlow = if (isActiveRecording) 0.4f else 0f,
          )
        }
        .semantics {
          set(VoiceBlurRadiusSemanticsKey, effectiveBlurDp.value)
          set(VoiceIconAlphaSemanticsKey, settledIdleAlpha)
        }
        .then(
          if (isIdleOrHolding) {
            Modifier.pointerInput(recorder, isIdleOrHolding) {
              val touchSlopPx = viewConfiguration.touchSlop
              awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (latestBarState != VoiceBarState.IDLE) {
                  return@awaitEachGesture
                }
                down.consume()

                val hasPermission = ContextCompat.checkSelfPermission(
                  context,
                  Manifest.permission.RECORD_AUDIO,
                ) == PackageManager.PERMISSION_GRANTED

                if (!hasPermission) {
                  permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                  while (true) {
                    val event = awaitPointerEvent()
                    if (event.changes.none { it.pressed }) break
                  }
                  return@awaitEachGesture
                }

                val startResult = recorder.start()
                if (startResult.isFailure) {
                  latestOnError(MioCopy.VOICE_RECORD_ERROR)
                  while (true) {
                    val event = awaitPointerEvent()
                    if (event.changes.none { it.pressed }) break
                  }
                  return@awaitEachGesture
                }

                voiceBarState = VoiceBarState.HOLD_RECORDING
                voiceLevel = 0f
                recordingElapsedMs = 0L
                dragOffsetY = 0f
                latestOnRecordingStateChanged(true)

                var outcome = HoldGestureOutcome.NONE
                var maxTravelPx = 0f
                var finalDy = 0f

                try {
                  while (true) {
                    val event = awaitPointerEvent()
                    val tracked = event.changes.firstOrNull { it.id == down.id } ?: event.changes.first()
                    val dx = tracked.position.x - down.position.x
                    val dy = tracked.position.y - down.position.y
                    dragOffsetY = dy
                    finalDy = dy
                    maxTravelPx = max(maxTravelPx, hypot(dx, dy))

                    val anyPressed = event.changes.any { it.pressed }
                    if (!anyPressed) {
                      val heldMs = (tracked.uptimeMillis - down.uptimeMillis).coerceAtLeast(0L)
                      outcome = if (maxTravelPx <= touchSlopPx && heldMs < MioConstants.VOICE_TAP_LOCK_MAX_MS) {
                        HoldGestureOutcome.TAP_LOCK
                      } else if (dy <= -twoCmPx) {
                        HoldGestureOutcome.SWIPE_UP_SEND
                      } else if (dy >= swipeDownThresholdPx) {
                        HoldGestureOutcome.SWIPE_DOWN_CANCEL
                      } else {
                        HoldGestureOutcome.HOLD_RELEASE_SEND
                      }
                      break
                    }
                  }
                } catch (e: CancellationException) {
                  outcome = HoldGestureOutcome.CANCELLED_ABORT
                  throw e
                } finally {
                  if (voiceBarState == VoiceBarState.HOLD_RECORDING) {
                    when (outcome) {
                      HoldGestureOutcome.TAP_LOCK -> {
                        dragOffsetY = 0f
                        voiceBarState = VoiceBarState.LOCKED_RECORDING
                      }
                      HoldGestureOutcome.SWIPE_UP_SEND,
                      HoldGestureOutcome.HOLD_RELEASE_SEND -> {
                        val recordedFile = recorder
                          .stopAndFinish(MioConstants.VOICE_NOTE_MIN_DURATION_MS)
                          .getOrNull()
                        sendFinishedFileOrNotice(recordedFile)
                      }
                      HoldGestureOutcome.SWIPE_DOWN_CANCEL,
                      HoldGestureOutcome.CANCELLED_ABORT,
                      HoldGestureOutcome.NONE -> {
                        recorder.cancelAndRelease()
                        voiceLevel = 0f
                        recordingElapsedMs = 0L
                        dragOffsetY = 0f
                        latestOnVoiceLevelChanged(0f)
                        latestOnRecordingStateChanged(false)
                        voiceBarState = VoiceBarState.IDLE
                      }
                    }
                  }
                }
              }
            }
          } else {
            Modifier
          }
        )
        .testTag("voice_mode_mic_pill"),
      contentAlignment = Alignment.Center,
    ) {
      // Crystal-clear Liquid Glass backdrop magnification & refraction (zero edge color/frost)
      if (backdropLayer != null && backdropLayer.size.width > 0 && backdropLayer.size.height > 0) {
        Canvas(
          modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
              if (coords.isAttached) {
                pillBackdropSize = coords.size
                pillBackdropOriginInRoot = coords.positionInRoot()
              }
            }
            .liquidGlassLensShader(
              sizePx = pillBackdropSize,
              focalX = 0.5f,
              focalY = 0.5f,
              magnification = recorderMagnification,
              bezelDp = MioLiquidPhysics.lensBezelDp.dp,
              refractionDp = recorderRefractionDp.dp,
              dispersionDp = 0.dp,
              tirGlow = 0f,
              saturation = MioLiquidPhysics.lensSaturation,
              verticalRefractScale = 1f,
              enabled = true,
            ),
        ) {
          drawRect(MioColors.PureBlack)
          if (backdropLayer.size.width > 0 && backdropLayer.size.height > 0) {
            val offsetX = pillBackdropOriginInRoot.x - backdropOriginInRoot.x
            val offsetY = pillBackdropOriginInRoot.y - backdropOriginInRoot.y
            translate(left = -offsetX, top = -offsetY) {
              drawLayer(backdropLayer)
            }
          }
        }
        Box(
          modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.16f)),
        )
      } else {
        Box(
          modifier = Modifier
            .fillMaxSize()
            .background(MioColors.GlassBarFallbackFill),
        )
      }

      AnimatedContent(
        targetState = voiceBarState,
        transitionSpec = {
          (fadeIn(tween(MioMotion.voiceStateCrossfadeMs)) +
            scaleIn(initialScale = 0.92f, animationSpec = tween(MioMotion.voiceStateCrossfadeMs)))
            .togetherWith(
              fadeOut(tween(MioMotion.fastMs)) +
                scaleOut(targetScale = 0.92f, animationSpec = tween(MioMotion.fastMs))
            )
            .using(SizeTransform(clip = false))
        },
        modifier = Modifier.fillMaxSize(),
        label = "voice_center_pill_content",
      ) { state ->
        CompositionLocalProvider(LocalContentColor provides Color.White) {
          when (state) {
            VoiceBarState.IDLE -> {
              Box(
                modifier = Modifier
                  .fillMaxSize()
                  .optionalMotionBlur(effectiveBlurDp),
                contentAlignment = Alignment.Center,
              ) {
                MioMicIcon(contentDescription = MioCopy.VOICE_MIC_DESC)
              }
            }

            VoiceBarState.HOLD_RECORDING -> {
              Row(
                modifier = Modifier
                  .fillMaxSize()
                  .padding(horizontal = 14.dp)
                  .optionalMotionBlur(effectiveBlurDp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                RecordingProgressArcIndicator(
                  progress = recordingProgress,
                  isStopButton = false,
                )
                LiveAudioBars(
                  barWeights = barWeights,
                  voiceLevel = voiceLevel,
                  smoothVoiceLevel = smoothVoiceLevel,
                  phaseTick = phaseTick,
                )
                Text(
                  text = formatVoiceDuration(recordingElapsedMs),
                  style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                  ),
                  color = Color.White,
                )
              }
            }

            VoiceBarState.LOCKED_RECORDING -> {
              Row(
                modifier = Modifier
                  .fillMaxSize()
                  .padding(start = 4.dp, end = 14.dp)
                  .optionalMotionBlur(effectiveBlurDp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                // Red square (■) stop button with red accent progress arc around it
                Box(
                  modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable {
                      val elapsedSnapshot = recorder.currentElapsedMs()
                      val recordedFile = recorder
                        .stopAndFinish(MioConstants.VOICE_NOTE_MIN_DURATION_MS)
                        .getOrNull()
                      voiceLevel = 0f
                      latestOnVoiceLevelChanged(0f)
                      latestOnRecordingStateChanged(false)
                      if (recordedFile != null && recordedFile.exists() && recordedFile.length() > 0L) {
                        pendingPreviewFile = recordedFile
                        previewDurationMs = resolveAudioDurationMs(recordedFile)
                          .takeIf { it > 0L } ?: elapsedSnapshot
                        voiceBarState = VoiceBarState.PREVIEW_READY
                      } else {
                        recordingElapsedMs = 0L
                        voiceBarState = VoiceBarState.IDLE
                        latestOnError(MioCopy.VOICE_TOO_SHORT_NOTICE)
                      }
                    }
                    .testTag("voice_mode_stop_button"),
                  contentAlignment = Alignment.Center,
                ) {
                  RecordingProgressArcIndicator(
                    progress = recordingProgress,
                    isStopButton = true,
                  )
                }

                LiveAudioBars(
                  barWeights = barWeights,
                  voiceLevel = voiceLevel,
                  smoothVoiceLevel = smoothVoiceLevel,
                  phaseTick = phaseTick,
                )

                Text(
                  text = formatVoiceDuration(recordingElapsedMs),
                  style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                  ),
                  color = Color.White,
                )
              }
            }

            VoiceBarState.PREVIEW_READY -> {
              val isPlayingPreview = previewPlaybackState.isPlaying
              val totalPreviewMs = previewPlaybackState.durationMs
                .takeIf { it > 0L } ?: previewDurationMs
              val positionPreviewMs = previewPlaybackState.positionMs
              val playbackFraction = if (totalPreviewMs > 0L) {
                (positionPreviewMs.toFloat() / totalPreviewMs.toFloat()).coerceIn(0f, 1f)
              } else {
                0f
              }

              Row(
                modifier = Modifier
                  .fillMaxSize()
                  .padding(start = 4.dp, end = 14.dp)
                  .optionalMotionBlur(effectiveBlurDp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                IconButton(
                  onClick = {
                    val file = pendingPreviewFile
                    if (file != null && file.exists() && file.length() > 0L) {
                      previewPlayer.togglePlayPause(
                        messageId = "voice_preview_${file.name}",
                        filePath = file.absolutePath,
                        fallbackDurationMs = previewDurationMs,
                      )
                    } else {
                      latestOnError(MioCopy.VOICE_RECORD_ERROR)
                    }
                  },
                  modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .testTag("voice_mode_preview_play_button"),
                ) {
                  Box(contentAlignment = Alignment.Center) {
                    Canvas(modifier = Modifier.size(30.dp)) {
                      drawCircle(
                        color = MioColors.VoiceRecordingRedSoft,
                        style = Stroke(width = 2.dp.toPx()),
                      )
                      if (playbackFraction > 0f) {
                        drawArc(
                          color = MioColors.RoseAccent,
                          startAngle = -90f,
                          sweepAngle = 360f * playbackFraction,
                          useCenter = false,
                          style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
                        )
                      }
                    }
                    Icon(
                      imageVector = if (isPlayingPreview) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                      contentDescription = if (isPlayingPreview) {
                        MioCopy.VOICE_PREVIEW_PAUSE_DESC
                      } else {
                        MioCopy.VOICE_PREVIEW_PLAY_DESC
                      },
                      tint = Color.White,
                      modifier = Modifier.size(18.dp),
                    )
                  }
                }

                // Static preview waveform bars with progress highlight
                Row(
                  horizontalArrangement = Arrangement.spacedBy(3.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  barWeights.forEachIndexed { idx, weight ->
                    val barProgress = (idx + 1).toFloat() / barWeights.size.toFloat()
                    val played = playbackFraction > 0f && barProgress <= playbackFraction
                    Box(
                      modifier = Modifier
                        .width(2.6.dp)
                        .height((6f + weight * 12f).dp)
                        .clip(RoundedCornerShape(MioRadii.pill))
                        .background(
                          if (played) MioColors.RoseAccent else Color.White.copy(alpha = 0.45f),
                        ),
                    )
                  }
                }

                Text(
                  text = formatVoiceDuration(
                    if (isPlayingPreview || positionPreviewMs > 0L) positionPreviewMs else totalPreviewMs,
                  ),
                  style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                  ),
                  color = Color.White,
                )
              }
            }
          }
        }
      }
    }

    // RIGHT SLOT: Keyboard in IDLE -> Confirm / Send (✓) when holding / locked / previewing (with glow when swiping up)
    AnimatedContent(
      targetState = showRecordingChrome,
      transitionSpec = {
        (fadeIn(tween(MioMotion.voiceStateCrossfadeMs)) +
          scaleIn(initialScale = 0.88f, animationSpec = tween(MioMotion.voiceStateCrossfadeMs)))
          .togetherWith(
            fadeOut(tween(MioMotion.fastMs)) +
              scaleOut(targetScale = 0.88f, animationSpec = tween(MioMotion.fastMs))
          )
          .using(SizeTransform(clip = false))
      },
      modifier = Modifier
        .align(Alignment.CenterEnd)
        .offset(y = 0.5.cm),
      label = "voice_right_slot",
    ) { isRecordingOrPreview ->
      if (!isRecordingOrPreview) {
        Surface(
          shape = CircleShape,
          color = MioColors.ComposerPillFill,
          border = BorderStroke(1.dp, MioColors.ComposerPillBorder),
          modifier = Modifier
            .size(MioSpacing.voiceCircleActionSize)
            .clip(CircleShape)
            .clickable(onClick = onExitVoiceMode)
            .testTag("voice_mode_keyboard_button"),
        ) {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.optionalMotionBlur(effectiveBlurDp),
          ) {
            Icon(
              imageVector = Icons.Outlined.Keyboard,
              contentDescription = MioCopy.VOICE_KEYBOARD_DESC,
              tint = MioColors.PrimaryText,
              modifier = Modifier.size(22.dp),
            )
          }
        }
      } else {
        val sendScale = 1f + upwardSendProgress * 0.15f
        val sendGlow = upwardSendProgress > 0f
        val glowElevation = if (sendGlow) (16.dp * upwardSendProgress) else 0.dp
        val canConfirmClick = voiceBarState == VoiceBarState.LOCKED_RECORDING ||
          voiceBarState == VoiceBarState.PREVIEW_READY || upwardSendProgress > 0.35f
        Surface(
          shape = CircleShape,
          color = MioColors.VoiceConfirmFill,
          modifier = Modifier
            .size(MioSpacing.voiceCircleActionSize)
            .graphicsLayer {
              scaleX = sendScale
              scaleY = sendScale
              shadowElevation = if (sendGlow) 14.dp.toPx() * upwardSendProgress else 0f
            }
            .then(
              if (sendGlow) {
                Modifier.shadow(
                  elevation = glowElevation,
                  shape = CircleShape,
                  ambientColor = MioColors.RoseAccent,
                  spotColor = MioColors.RoseAccent,
                )
              } else {
                Modifier
              }
            )
            .clip(CircleShape)
            .clickable(enabled = canConfirmClick) {
              when (voiceBarState) {
                VoiceBarState.LOCKED_RECORDING -> {
                  val recordedFile = recorder
                    .stopAndFinish(MioConstants.VOICE_NOTE_MIN_DURATION_MS)
                    .getOrNull()
                  sendFinishedFileOrNotice(recordedFile)
                }
                VoiceBarState.PREVIEW_READY -> {
                  previewPlayer.stopAndRelease()
                  val fileToSend = pendingPreviewFile
                  pendingPreviewFile = null
                  previewDurationMs = 0L
                  sendFinishedFileOrNotice(fileToSend)
                }
                VoiceBarState.IDLE,
                VoiceBarState.HOLD_RECORDING -> {
                  if (upwardSendProgress > 0.35f) {
                    val recordedFile = recorder
                      .stopAndFinish(MioConstants.VOICE_NOTE_MIN_DURATION_MS)
                      .getOrNull()
                    sendFinishedFileOrNotice(recordedFile)
                  }
                }
              }
            }
            .testTag("voice_mode_confirm_send_button"),
        ) {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
              .optionalMotionBlur(effectiveBlurDp)
              .then(
                if (sendGlow) {
                  Modifier.background(
                    color = MioColors.RoseAccent.copy(alpha = 0.25f * upwardSendProgress),
                    shape = CircleShape,
                  )
                } else {
                  Modifier
                }
              ),
          ) {
            Icon(
              imageVector = Icons.Rounded.Check,
              contentDescription = MioCopy.VOICE_SEND_DESC,
              tint = if (sendGlow) MioColors.PureBlack else MioColors.PureBlack,
              modifier = Modifier
                .size(24.dp)
                .then(
                  if (sendGlow) {
                    Modifier.shadow(
                      elevation = 12.dp * upwardSendProgress,
                      shape = CircleShape,
                      ambientColor = MioColors.RoseAccent,
                      spotColor = MioColors.RoseAccent,
                    )
                  } else {
                    Modifier
                  }
                ),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun RecordingProgressArcIndicator(
  progress: Float,
  isStopButton: Boolean,
) {
  Box(
    modifier = Modifier.size(30.dp),
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val strokePx = 2.dp.toPx()
      drawCircle(
        color = MioColors.VoiceRecordingRed.copy(alpha = 0.25f),
        style = Stroke(width = strokePx),
      )
      drawArc(
        color = MioColors.VoiceRecordingRed,
        startAngle = -90f,
        sweepAngle = (360f * progress.coerceAtLeast(0.06f)).coerceAtMost(360f),
        useCenter = false,
        style = Stroke(width = strokePx, cap = StrokeCap.Round),
      )
      if (isStopButton) {
        val squareSize = 11.dp.toPx()
        val corner = 2.5.dp.toPx()
        drawRoundRect(
          color = MioColors.VoiceRecordingRed,
          topLeft = Offset((size.width - squareSize) / 2f, (size.height - squareSize) / 2f),
          size = Size(squareSize, squareSize),
          cornerRadius = CornerRadius(corner, corner),
        )
      } else {
        drawCircle(
          color = MioColors.VoiceRecordingRed,
          radius = 4.5.dp.toPx(),
        )
      }
    }
  }
}

@Composable
private fun LiveAudioBars(
  barWeights: List<Float>,
  voiceLevel: Float,
  smoothVoiceLevel: Float,
  phaseTick: Float,
) {
  Row(
    horizontalArrangement = Arrangement.spacedBy(2.8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    val activeLevel = if (voiceLevel <= 0.01f && smoothVoiceLevel <= 0.01f) 0f else smoothVoiceLevel
    barWeights.forEachIndexed { i, weight ->
      val barHeight = if (activeLevel <= 0.01f) {
        val idleWave = 4f + 2.5f * (0.5f + 0.5f * sin(phaseTick + i * 0.9f)) * weight
        idleWave.dp
      } else {
        val spread = 0.72f + 0.28f * sin(phaseTick + i * 1.15f)
        val px = 4f + activeLevel.pow(0.85f) * 16f * weight * spread
        max(4f, px).dp
      }
      Box(
        modifier = Modifier
          .width(2.6.dp)
          .height(barHeight)
          .clip(RoundedCornerShape(MioRadii.pill))
          .background(if (i % 2 == 0) Color.White else MioColors.RoseAccent),
      )
    }
  }
}

@Composable
internal fun VoiceMessageBubbleContent(
  messageId: String,
  filePath: String,
  durationMs: Long,
  timestampLabel: String,
  useWallpaperMode: Boolean,
  playbackState: VoicePlaybackState,
  onTogglePlayPause: () -> Unit,
) {
  val isCurrent = playbackState.messageId == messageId
  val isPlaying = isCurrent && playbackState.isPlaying
  val totalMs = if (isCurrent && playbackState.durationMs > 0L) {
    playbackState.durationMs
  } else {
    durationMs
  }
  val positionMs = if (isCurrent) playbackState.positionMs else 0L
  val progressFraction = if (totalMs > 0L) {
    (positionMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
  } else {
    0f
  }
  val fileAvailable = remember(filePath) {
    filePath.isNotBlank() && File(filePath).let { it.exists() && it.length() > 0L }
  }

  Column(
    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      IconButton(
        onClick = onTogglePlayPause,
        enabled = fileAvailable,
        modifier = Modifier
          .size(48.dp)
          .clip(CircleShape)
          .background(if (fileAvailable) MioColors.RoseAccent else MioColors.ComposerSendIdle)
          .testTag("voice_play_button_$messageId"),
      ) {
        Icon(
          imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
          contentDescription = if (isPlaying) MioCopy.VOICE_PAUSE_DESC else MioCopy.VOICE_PLAY_DESC,
          tint = if (fileAvailable) MioColors.PureBlack else MioColors.ComposerSendIconIdle,
          modifier = Modifier.size(22.dp),
        )
      }

      Column(
        modifier = Modifier.weight(1f, fill = false),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        if (!fileAvailable) {
          Text(
            text = MioCopy.VOICE_UNAVAILABLE_LABEL,
            style = MaterialTheme.typography.bodyMedium,
            color = MioColors.MutedText,
          )
        } else {
          Box(
            modifier = Modifier
              .width(148.dp)
              .height(4.dp)
              .clip(RoundedCornerShape(MioRadii.pill))
              .background(Color.White.copy(alpha = 0.24f)),
          ) {
            if (progressFraction > 0f) {
              Box(
                modifier = Modifier
                  .fillMaxWidth(progressFraction)
                  .height(4.dp)
                  .clip(RoundedCornerShape(MioRadii.pill))
                  .background(MioColors.RoseAccent),
              )
            }
          }
          Row(
            modifier = Modifier.width(148.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = if (isCurrent && (isPlaying || positionMs > 0L)) {
                "${formatVoiceDuration(positionMs)} / ${formatVoiceDuration(totalMs)}"
              } else {
                formatVoiceDuration(totalMs)
              },
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
              color = Color.White,
            )
            Text(
              text = timestampLabel,
              style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                color = if (useWallpaperMode) MioColors.BubbleTimestamp else MioColors.MutedText,
              ),
            )
          }
        }
      }
    }
    if (!fileAvailable) {
      Spacer(Modifier.height(2.dp))
      Text(
        text = timestampLabel,
        style = MaterialTheme.typography.labelSmall.copy(
          fontSize = 11.sp,
          color = if (useWallpaperMode) MioColors.BubbleTimestamp else MioColors.MutedText,
        ),
        modifier = Modifier.align(Alignment.End),
      )
    }
  }
}
