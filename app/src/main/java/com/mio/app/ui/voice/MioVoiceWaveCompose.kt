package com.mio.app.ui.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.InfiniteAnimationPolicy
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Configuration for Mio's Siri-style glowing voice recording aura and pulsating audio orb.
 */
object MioWaveConfig {
    const val START_CENTER_Y_PCT = 1.05f         // Emerges smoothly from below bottom edge
    const val STOP_CENTER_Y_PCT = 0.68f          // Resting position above the mic pill
    const val RISE_DURATION_SEC = 0.65f          // Rapid smooth rise
    const val BREATH_AMPLITUDE_DP = 4.0f         // Breathing pulse amplitude while holding
    const val ORB_RADIUS_DP = 56.0f              // Radiant glowing voice orb radius
    const val SEND_GLIDE_DP = 120.0f             // Forward glide on send
    const val SEND_DISSOLVE_DURATION_MS = 850f   // Clean dissolve on send
    const val CANCEL_RETREAT_DURATION_MS = 380f  // Quick retreat on cancel
}

private enum class MioVoicePhase { IDLE, RECORDING, SENDING_DISSOLVE, CANCEL_RETREAT }

private fun clamp01(v: Float): Float = v.coerceIn(0f, 1f)
private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
private fun smoothstep(t: Float): Float {
    val x = clamp01(t)
    return x * x * (3f - 2f * x)
}
private fun easeOutCubic(t: Float): Float = 1f - (1f - clamp01(t)).pow(3)
private fun easeOutQuart(t: Float): Float = 1f - (1f - clamp01(t)).pow(4)
private fun easeInOutCubic(t: Float): Float {
    val x = clamp01(t)
    return if (x < 0.5f) 4f * x * x * x else 1f - (-2f * x + 2f).pow(3) / 2f
}

/**
 * Native Kotlin MediaRecorder helper that streams real microphone amplitude (0f..1f).
 * Requires <uses-permission android:name="android.permission.RECORD_AUDIO" /> in AndroidManifest.xml.
 */
class MioVoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private val handler = Handler(Looper.getMainLooper())
    private var active = false

    fun start(onAmplitude: (Float) -> Unit): Boolean {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted || active) return false

        return try {
            val file = File(context.cacheDir, "mio_voice_${System.currentTimeMillis()}.m4a")
            outputFile = file
            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mr.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(96_000)
                setAudioSamplingRate(44_100)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            recorder = mr
            active = true

            val poll = object : Runnable {
                override fun run() {
                    if (!active) return
                    val raw = try {
                        recorder?.maxAmplitude ?: 0 // 0..32767
                    } catch (_: Exception) {
                        0
                    }
                    val normalized = if (raw < 900) 0f else min(1f, (raw - 900f) / 14_000f)
                    onAmplitude(normalized)
                    handler.postDelayed(this, 33L)
                }
            }
            handler.post(poll)
            true
        } catch (_: Exception) {
            stop(discard = true)
            false
        }
    }

    fun stop(discard: Boolean): File? {
        active = false
        handler.removeCallbacksAndMessages(null)
        val file = outputFile
        try {
            recorder?.stop()
        } catch (_: Exception) {
            if (discard) file?.delete()
        } finally {
            try { recorder?.release() } catch (_: Exception) {}
            recorder = null
        }
        if (discard) {
            file?.delete()
            outputFile = null
            return null
        }
        return file
    }
}

private val Int.cm: Dp
    get() = (this * (160f / 2.54f)).dp

private val Double.cm: Dp
    get() = (this * (160.0 / 2.54)).dp

/**
 * Drop-in wrapper for Mio's chat screen.
 */
@Composable
fun MioVoiceWaveScreen(
    modifier: Modifier = Modifier,
    onSendVoiceNote: (File) -> Unit,
    chatContent: @Composable () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val recorder = remember { MioVoiceRecorder(context) }
    val cancelHorizThresholdPx = with(density) { 56.dp.toPx() }
    val cancelUpThresholdPx = with(density) { 52.dp.toPx() }

    var isRecording by remember { mutableStateOf(false) }
    var sendTrigger by remember { mutableIntStateOf(0) }
    var voiceLevel by remember { mutableFloatStateOf(0f) }

    DisposableEffect(Unit) {
        onDispose { recorder.stop(discard = true) }
    }

    Box(modifier = modifier.fillMaxSize()) {
        MioVoiceWaveOverlay(
            isRecording = isRecording,
            sendTrigger = sendTrigger,
            voiceLevel = voiceLevel,
            statusBottomPadding = 136.dp,
            modifier = Modifier.fillMaxSize(),
        ) {
            chatContent()
        }

        // Hold-to-record mic pill with real-voice-driven |I||Il equalizer bars
        MioMicHoldPill(
            isRecording = isRecording,
            voiceLevel = voiceLevel,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 26.dp + 0.5.cm + 0.2.cm)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        voiceLevel = 0f
                        isRecording = true
                        recorder.start { amp -> voiceLevel = amp }

                        var cancelled = false
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val anyPressed = event.changes.any { it.pressed }
                                if (!anyPressed) break
                                val tracked = event.changes.firstOrNull { it.id == down.id } ?: event.changes.first()
                                val dx = abs(tracked.position.x - down.position.x)
                                val dyUp = down.position.y - tracked.position.y
                                if (tracked.position.y < -cancelUpThresholdPx ||
                                    dyUp > cancelUpThresholdPx ||
                                    dx > cancelHorizThresholdPx
                                ) {
                                    cancelled = true
                                    break
                                }
                            }
                        } catch (e: CancellationException) {
                            cancelled = true
                            throw e
                        } finally {
                            isRecording = false
                            voiceLevel = 0f
                            val audioFile = recorder.stop(discard = cancelled)
                            if (!cancelled) {
                                sendTrigger++
                                if (audioFile != null && audioFile.exists() && audioFile.length() > 0L) {
                                    onSendVoiceNote(audioFile)
                                }
                            }
                        }
                    }
                }
        )
    }
}

/**
 * External-state-driven Siri-style glowing voice aura and pulsating audio orb overlay.
 */
@Composable
fun MioVoiceWaveOverlay(
    isRecording: Boolean,
    sendTrigger: Int,
    voiceLevel: Float = 0f,
    modifier: Modifier = Modifier,
    statusBottomPadding: Dp = 136.dp,
    chatContent: @Composable BoxScope.() -> Unit
) {
    val density = LocalDensity.current

    var phase by remember { mutableStateOf(MioVoicePhase.IDLE) }
    var lastHandledSendTrigger by remember { mutableIntStateOf(sendTrigger) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    var releaseStartYPx by remember { mutableFloatStateOf(0f) }
    var releaseStartStrength by remember { mutableFloatStateOf(0f) }
    var retreatStartPct by remember { mutableFloatStateOf(MioWaveConfig.STOP_CENTER_Y_PCT) }

    val waveCenterPctState = remember { mutableFloatStateOf(MioWaveConfig.START_CENTER_Y_PCT) }
    val strengthState = remember { mutableFloatStateOf(0f) }
    val statusOpacityState = remember { mutableFloatStateOf(0f) }
    var shaderTime by remember { mutableFloatStateOf(0f) }
    val latestVoiceLevel by rememberUpdatedState(voiceLevel)

    val isStatusVisible by remember { derivedStateOf { statusOpacityState.floatValue > 0.01f } }

    LaunchedEffect(isRecording, sendTrigger) {
        val hPx = containerSize.height.toFloat().coerceAtLeast(1f)
        val currentYPx = waveCenterPctState.floatValue * hPx

        if (isRecording) {
            lastHandledSendTrigger = sendTrigger
            phase = MioVoicePhase.RECORDING
        } else if (sendTrigger != lastHandledSendTrigger) {
            lastHandledSendTrigger = sendTrigger
            releaseStartYPx = if (phase == MioVoicePhase.RECORDING) currentYPx else MioWaveConfig.STOP_CENTER_Y_PCT * hPx
            releaseStartStrength = strengthState.floatValue
            phase = MioVoicePhase.SENDING_DISSOLVE
        } else if (phase == MioVoicePhase.RECORDING) {
            retreatStartPct = (currentYPx / hPx).coerceIn(0f, MioWaveConfig.START_CENTER_Y_PCT)
            releaseStartStrength = strengthState.floatValue
            statusOpacityState.floatValue = 0f
            phase = MioVoicePhase.CANCEL_RETREAT
        }
    }

    LaunchedEffect(phase) {
        if (phase == MioVoicePhase.IDLE) {
            waveCenterPctState.floatValue = MioWaveConfig.START_CENTER_Y_PCT
            strengthState.floatValue = 0f
            statusOpacityState.floatValue = 0f
            return@LaunchedEffect
        }

        val inComposeTest = coroutineContext[InfiniteAnimationPolicy] != null
        val startNanos = withFrameNanos { it }
        var prevNanos = startNanos

        while (true) {
            val nowNanos = withFrameNanos { it }
            val elapsed = (nowNanos - startNanos) / 1_000_000_000f
            val dt = ((nowNanos - prevNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
            prevNanos = nowNanos
            shaderTime += dt

            when (phase) {
                MioVoicePhase.RECORDING -> {
                    val riseT = clamp01(elapsed / MioWaveConfig.RISE_DURATION_SEC)
                    val easedRise = easeOutQuart(riseT)
                    waveCenterPctState.floatValue = lerp(MioWaveConfig.START_CENTER_Y_PCT, MioWaveConfig.STOP_CENTER_Y_PCT, easedRise)

                    val strength = smoothstep(elapsed / 0.22f)
                    strengthState.floatValue = strength
                    statusOpacityState.floatValue = strength

                    if (inComposeTest && elapsed >= 0.35f) break
                }

                MioVoicePhase.SENDING_DISSOLVE -> {
                    val durSec = MioWaveConfig.SEND_DISSOLVE_DURATION_MS / 1000f
                    val t = clamp01(elapsed / durSec)
                    val glideT = easeOutCubic(t)
                    val dissolve = 1f - smoothstep(t)

                    val hPx = containerSize.height.toFloat().coerceAtLeast(1f)
                    val glidePx = with(density) { MioWaveConfig.SEND_GLIDE_DP.dp.toPx() }
                    waveCenterPctState.floatValue = (releaseStartYPx - glidePx * glideT) / hPx

                    strengthState.floatValue = releaseStartStrength * dissolve
                    statusOpacityState.floatValue = 1f - smoothstep((t - 0.7f) / 0.3f)

                    if (t >= 1f) {
                        phase = MioVoicePhase.IDLE
                        break
                    }
                }

                MioVoicePhase.CANCEL_RETREAT -> {
                    val durSec = MioWaveConfig.CANCEL_RETREAT_DURATION_MS / 1000f
                    val t = clamp01(elapsed / durSec)
                    val eased = easeInOutCubic(t)
                    val shrink = 1f - smoothstep(t)

                    waveCenterPctState.floatValue = lerp(retreatStartPct, MioWaveConfig.START_CENTER_Y_PCT, eased)
                    strengthState.floatValue = releaseStartStrength * shrink
                    statusOpacityState.floatValue = 0f

                    if (t >= 1f) {
                        phase = MioVoicePhase.IDLE
                        break
                    }
                }

                MioVoicePhase.IDLE -> break
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
    ) {
        // 1. Unmodified chat messages layer (100% crisp)
        Box(
            modifier = Modifier.fillMaxSize(),
            content = chatContent
        )

        // 3. Floating status pill: "Listening..." while held, "Sending..." on release
        if (isStatusVisible) {
            MioStatusPill(
                label = if (phase == MioVoicePhase.RECORDING) "Listening" else "Sending",
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = statusBottomPadding)
                    .graphicsLayer {
                        val op = statusOpacityState.floatValue
                        alpha = op
                        translationY = lerp(14f, 0f, op) * density.density
                    }
            )
        }
    }
}

@Composable
private fun MioStatusPill(label: String, modifier: Modifier = Modifier) {
    val infinite = rememberInfiniteTransition(label = "mio_dots")
    val dot1 by infinite.animateFloat(
        initialValue = 0.25f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(600, easing = LinearEasing), RepeatMode.Reverse),
        label = "d1"
    )
    val dot2 by infinite.animateFloat(
        initialValue = 0.25f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(600, delayMillis = 180, easing = LinearEasing), RepeatMode.Reverse),
        label = "d2"
    )
    val dot3 by infinite.animateFloat(
        initialValue = 0.25f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(600, delayMillis = 360, easing = LinearEasing), RepeatMode.Reverse),
        label = "d3"
    )

    Row(
        modifier = modifier
            .shadow(10.dp, RoundedCornerShape(999.dp), ambientColor = Color(0x24111318))
            .clip(RoundedCornerShape(999.dp))
            .background(Color(0xC2FFFFFF))
            .border(1.dp, Color(0xEBFFFFFF), RoundedCornerShape(999.dp))
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = Color(0xFF14171F),
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium
        )
        Text(".", color = Color(0xFF14171F).copy(alpha = dot1), fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Text(".", color = Color(0xFF14171F).copy(alpha = dot2), fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Text(".", color = Color(0xFF14171F).copy(alpha = dot3), fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun MioMicHoldPill(
    isRecording: Boolean,
    voiceLevel: Float,
    modifier: Modifier = Modifier
) {
    val pulseInfinite = rememberInfiniteTransition(label = "mic_pulse")
    val phaseTick by pulseInfinite.animateFloat(
        initialValue = 0f, targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(460, easing = LinearEasing), RepeatMode.Restart),
        label = "bar_phase"
    )
    val pillWidth by androidx.compose.animation.core.animateDpAsState(
        targetValue = if (isRecording) 98.dp else 82.dp,
        animationSpec = tween(220),
        label = "mio_mic_pill_width"
    )

    val barWeights = remember { listOf(0.68f, 0.85f, 1.0f, 0.92f, 1.0f, 0.84f, 0.66f) }

    Box(
        modifier = modifier
            .height(46.dp)
            .width(pillWidth)
            .shadow(
                elevation = 8.dp,
                shape = RoundedCornerShape(999.dp),
                ambientColor = Color(0x66111318),
                spotColor = Color(0x66111318)
            )
            .clip(RoundedCornerShape(999.dp))
            .background(Color(0xFF14161B))
            .border(1.5.dp, Color(0xD9FFFFFF), RoundedCornerShape(999.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (!isRecording) {
            Icon(
                imageVector = Icons.Rounded.Mic,
                contentDescription = "Hold to record voice message",
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        } else {
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                barWeights.forEachIndexed { i, weight ->
                    val barHeight = if (voiceLevel <= 0.01f) {
                        4.dp
                    } else {
                        val spread = 0.72f + 0.28f * sin(phaseTick + i * 1.15f)
                        val px = 4f + voiceLevel.pow(0.85f) * 16f * weight * spread
                        max(4f, px).dp
                    }
                    Box(
                        modifier = Modifier
                            .width(2.8.dp)
                            .height(barHeight)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White)
                    )
                }
            }
        }
    }
}
