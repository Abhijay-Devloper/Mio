package com.example.core.media

import android.content.Context
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import com.example.core.config.MioConstants
import java.io.File
import java.util.Locale

interface VoiceNoteRecorder {
  fun start(): Result<Unit>
  fun stopAndFinish(minDurationMs: Long = MioConstants.VOICE_NOTE_MIN_DURATION_MS): Result<File?>
  fun cancelAndRelease()
  fun currentElapsedMs(): Long
  fun currentAmplitude(): Float = 0f
}

class AndroidVoiceNoteRecorder(
  private val context: Context,
  private val onMaxDurationReached: () -> Unit = {},
) : VoiceNoteRecorder {

  private var mediaRecorder: MediaRecorder? = null
  private var activeOutputFile: File? = null
  private var startedElapsedRealtimeMs: Long = 0L

  override fun start(): Result<Unit> {
    cancelAndRelease()
    val outputFile = try {
      File.createTempFile("mio_voice_", ".m4a", context.cacheDir)
    } catch (e: Exception) {
      return Result.failure(e)
    }

    val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      MediaRecorder(context)
    } else {
      @Suppress("DEPRECATION")
      MediaRecorder()
    }

    return try {
      recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
      recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
      recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
      recorder.setAudioChannels(1)
      recorder.setAudioSamplingRate(MioConstants.VOICE_NOTE_SAMPLE_RATE_HZ)
      recorder.setAudioEncodingBitRate(MioConstants.VOICE_NOTE_BIT_RATE)
      recorder.setMaxDuration(MioConstants.VOICE_NOTE_MAX_DURATION_MS.toInt())
      recorder.setOnInfoListener { _, what, _ ->
        if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) {
          onMaxDurationReached()
        }
      }
      recorder.setOutputFile(outputFile.absolutePath)
      recorder.prepare()
      recorder.start()
      mediaRecorder = recorder
      activeOutputFile = outputFile
      startedElapsedRealtimeMs = SystemClock.elapsedRealtime()
      Result.success(Unit)
    } catch (e: Exception) {
      releaseRecorderSafely(recorder)
      deleteFileSafely(outputFile)
      mediaRecorder = null
      activeOutputFile = null
      startedElapsedRealtimeMs = 0L
      Result.failure(e)
    }
  }

  override fun stopAndFinish(minDurationMs: Long): Result<File?> {
    val recorder = mediaRecorder
    val outputFile = activeOutputFile
    val elapsedMs = currentElapsedMs()

    mediaRecorder = null
    activeOutputFile = null
    startedElapsedRealtimeMs = 0L

    if (recorder == null || outputFile == null) {
      deleteFileSafely(outputFile)
      return Result.success(null)
    }

    var stopSucceeded = false
    try {
      recorder.stop()
      stopSucceeded = true
    } catch (_: RuntimeException) {
      stopSucceeded = false
    } finally {
      releaseRecorderSafely(recorder)
    }

    val valid = stopSucceeded &&
      elapsedMs >= minDurationMs &&
      outputFile.exists() &&
      outputFile.length() > 0L

    return if (valid) {
      Result.success(outputFile)
    } else {
      deleteFileSafely(outputFile)
      Result.success(null)
    }
  }

  override fun cancelAndRelease() {
    val recorder = mediaRecorder
    val outputFile = activeOutputFile
    mediaRecorder = null
    activeOutputFile = null
    startedElapsedRealtimeMs = 0L

    if (recorder != null) {
      runCatching { recorder.stop() }
      releaseRecorderSafely(recorder)
    }
    deleteFileSafely(outputFile)
  }

  override fun currentElapsedMs(): Long {
    val started = startedElapsedRealtimeMs
    return if (started > 0L) (SystemClock.elapsedRealtime() - started).coerceAtLeast(0L) else 0L
  }

  override fun currentAmplitude(): Float {
    val recorder = mediaRecorder ?: return 0f
    val raw = try {
      recorder.maxAmplitude
    } catch (_: Exception) {
      0
    }
    return if (raw < 900) 0f else kotlin.math.min(1f, (raw - 900f) / 14_000f)
  }

  private fun releaseRecorderSafely(recorder: MediaRecorder) {
    runCatching { recorder.reset() }
    runCatching { recorder.release() }
  }

  private fun deleteFileSafely(file: File?) {
    if (file != null) {
      runCatching { file.delete() }
    }
  }
}

data class VoicePlaybackState(
  val messageId: String? = null,
  val isPlaying: Boolean = false,
  val positionMs: Long = 0L,
  val durationMs: Long = 0L,
)

class VoiceNotePlayerController(
  private val onStateChanged: (VoicePlaybackState) -> Unit,
) {
  private var mediaPlayer: MediaPlayer? = null
  private var currentState = VoicePlaybackState()

  fun togglePlayPause(messageId: String, filePath: String, fallbackDurationMs: Long): Boolean {
    if (filePath.isBlank()) return false
    val file = File(filePath)
    if (!file.exists() || file.length() <= 0L) return false

    val activePlayer = mediaPlayer
    if (currentState.messageId == messageId && activePlayer != null) {
      return try {
        if (activePlayer.isPlaying) {
          activePlayer.pause()
          updateState(
            currentState.copy(
              isPlaying = false,
              positionMs = activePlayer.currentPosition.toLong().coerceAtLeast(0L),
            )
          )
        } else {
          activePlayer.start()
          updateState(currentState.copy(isPlaying = true))
        }
        true
      } catch (_: Exception) {
        stopAndRelease()
        false
      }
    }

    stopAndRelease()
    val player = MediaPlayer()
    return try {
      player.setDataSource(file.absolutePath)
      player.prepare()
      val totalDurationMs = player.duration.toLong().takeIf { it > 0L } ?: fallbackDurationMs
      player.setOnCompletionListener {
        stopAndRelease()
      }
      player.setOnErrorListener { _, _, _ ->
        stopAndRelease()
        true
      }
      player.start()
      mediaPlayer = player
      updateState(
        VoicePlaybackState(
          messageId = messageId,
          isPlaying = true,
          positionMs = 0L,
          durationMs = totalDurationMs,
        )
      )
      true
    } catch (_: Exception) {
      runCatching { player.reset() }
      runCatching { player.release() }
      stopAndRelease()
      false
    }
  }

  fun syncProgress() {
    val player = mediaPlayer ?: return
    if (!currentState.isPlaying) return
    runCatching {
      if (player.isPlaying) {
        val pos = player.currentPosition.toLong().coerceAtLeast(0L)
        val dur = player.duration.toLong().takeIf { it > 0L } ?: currentState.durationMs
        updateState(currentState.copy(positionMs = pos, durationMs = dur))
      }
    }
  }

  fun stopAndRelease() {
    val player = mediaPlayer
    mediaPlayer = null
    if (player != null) {
      runCatching {
        if (player.isPlaying) player.stop()
      }
      runCatching { player.reset() }
      runCatching { player.release() }
    }
    if (currentState != VoicePlaybackState()) {
      updateState(VoicePlaybackState())
    }
  }

  private fun updateState(next: VoicePlaybackState) {
    currentState = next
    onStateChanged(next)
  }
}

fun resolveAudioDurationMs(file: File): Long {
  if (!file.exists() || file.length() <= 0L) return 0L
  val retriever = MediaMetadataRetriever()
  return try {
    retriever.setDataSource(file.absolutePath)
    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
  } catch (_: Exception) {
    0L
  } finally {
    runCatching { retriever.release() }
  }
}

fun formatVoiceDuration(durationMs: Long): String {
  val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
  val minutes = totalSeconds / 60L
  val seconds = totalSeconds % 60L
  return String.format(Locale.US, "%d:%02d", minutes, seconds)
}
