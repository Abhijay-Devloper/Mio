package com.example.core.feedback

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.SoundPool
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.example.R
import com.example.core.config.CatMood

/**
 * Plays subtle iOS-style message send/receive haptic audio feedback and mood-specific
 * haptic/sound patterns safely while respecting silent mode, vibration mode, and DND.
 */
open class MoodFeedbackManager(private val context: Context) {

  private val appContext = context.applicationContext
  private val lock = Any()
  private var soundPool: SoundPool? = null
  private var sendSoundId: Int = 0
  private var receiveSoundId: Int = 0
  private val loadedSoundIds = mutableSetOf<Int>()
  private val pendingPlaySoundIds = mutableSetOf<Int>()
  private var released = false

  init {
    runCatching {
      synchronized(lock) {
        ensureSoundPoolLocked()
      }
    }
  }

  open fun playMessageSentFeedback(
    hapticsEnabled: Boolean = true,
    soundsEnabled: Boolean = true,
  ) {
    if (hapticsEnabled && canPlayHaptic()) {
      playSendHaptic()
    }
    if (soundsEnabled && canPlaySound()) {
      playBundledMessageSound(isSend = true)
    }
  }

  open fun playMessageReceivedFeedback(
    hapticsEnabled: Boolean = true,
    soundsEnabled: Boolean = true,
  ) {
    if (hapticsEnabled && canPlayHaptic()) {
      playReceiveHaptic()
    }
    if (soundsEnabled && canPlaySound()) {
      playBundledMessageSound(isSend = false)
    }
  }

  open fun triggerMoodFeedback(
    mood: CatMood,
    hapticsEnabled: Boolean,
    soundsEnabled: Boolean,
  ) {
    if (hapticsEnabled && canPlayHaptic()) {
      playHaptic(mood)
    }
    if (soundsEnabled && canPlaySound()) {
      playSound(mood)
    }
  }

  @Suppress("DEPRECATION")
  open fun playLightTick() {
    if (!canPlayHaptic()) return
    try {
      val vibrator = getVibrator() ?: return
      if (!vibrator.hasVibrator()) return
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
      } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        vibrator.vibrate(VibrationEffect.createOneShot(18L, 80))
      } else {
        vibrator.vibrate(18L)
      }
    } catch (e: Exception) {
      Log.w(TAG, "Tick haptic skipped: ${e.message}")
    }
  }

  open fun release() {
    val poolToRelease: SoundPool?
    synchronized(lock) {
      released = true
      poolToRelease = soundPool
      soundPool = null
      sendSoundId = 0
      receiveSoundId = 0
      loadedSoundIds.clear()
      pendingPlaySoundIds.clear()
    }
    runCatching { poolToRelease?.release() }
  }

  internal fun canPlaySound(): Boolean {
    val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    val ringerMode = audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
    if (ringerMode != AudioManager.RINGER_MODE_NORMAL) {
      return false
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
      val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
      val filter = nm?.currentInterruptionFilter
      if (filter == NotificationManager.INTERRUPTION_FILTER_NONE ||
        filter == NotificationManager.INTERRUPTION_FILTER_ALARMS
      ) {
        return false
      }
    }
    return true
  }

  internal fun canPlayHaptic(): Boolean {
    val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    val ringerMode = audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
    if (ringerMode == AudioManager.RINGER_MODE_SILENT) {
      return false
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
      val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
      if (nm?.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_NONE) {
        return false
      }
    }
    return true
  }

  private fun ensureSoundPoolLocked(): SoundPool? {
    if (released) return null
    soundPool?.let { return it }
    val attrs = AudioAttributes.Builder()
      .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
      .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
      .build()
    val pool = SoundPool.Builder()
      .setMaxStreams(4)
      .setAudioAttributes(attrs)
      .build()
    pool.setOnLoadCompleteListener { sp, sampleId, status ->
      if (status == 0 && sampleId != 0) {
        val shouldPlay = synchronized(lock) {
          if (released) return@synchronized false
          loadedSoundIds.add(sampleId)
          pendingPlaySoundIds.remove(sampleId)
        }
        if (shouldPlay && canPlaySound()) {
          runCatching {
            sp.play(sampleId, MESSAGE_SOUND_VOLUME, MESSAGE_SOUND_VOLUME, 1, 0, 1.0f)
          }
        }
      }
    }
    sendSoundId = runCatching { pool.load(appContext, R.raw.mio_msg_send, 1) }.getOrDefault(0)
    receiveSoundId = runCatching { pool.load(appContext, R.raw.mio_msg_receive, 1) }.getOrDefault(0)
    soundPool = pool
    return pool
  }

  private fun playBundledMessageSound(isSend: Boolean) {
    try {
      val playParams: Pair<SoundPool, Int>? = synchronized(lock) {
        if (released) return
        val pool = ensureSoundPoolLocked() ?: return
        val soundId = if (isSend) sendSoundId else receiveSoundId
        if (soundId == 0) return
        if (soundId in loadedSoundIds) {
          pool to soundId
        } else {
          pendingPlaySoundIds.add(soundId)
          null
        }
      }
      if (playParams != null) {
        val (pool, soundId) = playParams
        pool.play(soundId, MESSAGE_SOUND_VOLUME, MESSAGE_SOUND_VOLUME, 1, 0, 1.0f)
      }
    } catch (e: Exception) {
      Log.w(TAG, "Message sound skipped safely: ${e.message}")
    }
  }

  @Suppress("DEPRECATION")
  private fun playSendHaptic() {
    try {
      val vibrator = getVibrator() ?: return
      if (!vibrator.hasVibrator()) return
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        if (vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK)) {
          val effect = VibrationEffect.startComposition()
            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.45f)
            .compose()
          vibrator.vibrate(effect)
          return
        }
      }
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
      } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val effect = if (vibrator.hasAmplitudeControl()) {
          VibrationEffect.createOneShot(12L, 68)
        } else {
          VibrationEffect.createOneShot(12L, VibrationEffect.DEFAULT_AMPLITUDE)
        }
        vibrator.vibrate(effect)
      } else {
        vibrator.vibrate(10L)
      }
    } catch (e: Exception) {
      Log.w(TAG, "Send haptic skipped: ${e.message}")
    }
  }

  @Suppress("DEPRECATION")
  private fun playReceiveHaptic() {
    try {
      val vibrator = getVibrator() ?: return
      if (!vibrator.hasVibrator()) return
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        if (vibrator.areAllPrimitivesSupported(
            VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
            VibrationEffect.Composition.PRIMITIVE_TICK,
          )
        ) {
          val effect = VibrationEffect.startComposition()
            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.45f, 0)
            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.38f, 45)
            .compose()
          vibrator.vibrate(effect)
          return
        } else if (vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK)) {
          val effect = VibrationEffect.startComposition()
            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.40f, 0)
            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.30f, 50)
            .compose()
          vibrator.vibrate(effect)
          return
        }
      }
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
      } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val effect = if (vibrator.hasAmplitudeControl()) {
          VibrationEffect.createWaveform(longArrayOf(0L, 12L, 48L, 10L), intArrayOf(0, 52, 0, 76), -1)
        } else {
          VibrationEffect.createOneShot(14L, VibrationEffect.DEFAULT_AMPLITUDE)
        }
        vibrator.vibrate(effect)
      } else {
        vibrator.vibrate(12L)
      }
    } catch (e: Exception) {
      Log.w(TAG, "Receive haptic skipped: ${e.message}")
    }
  }

  @Suppress("DEPRECATION")
  private fun playHaptic(mood: CatMood) {
    try {
      val vibrator = getVibrator() ?: return
      if (!vibrator.hasVibrator()) return
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val effect = if (vibrator.hasAmplitudeControl()) {
          VibrationEffect.createWaveform(mood.hapticTimingsMs, mood.hapticAmplitudes, -1)
        } else {
          VibrationEffect.createWaveform(mood.hapticTimingsMs, -1)
        }
        vibrator.vibrate(effect)
      } else {
        vibrator.vibrate(mood.hapticTimingsMs, -1)
      }
    } catch (e: Exception) {
      Log.w(TAG, "Mood haptic failed safely: ${e.message}")
    }
  }

  private fun playSound(mood: CatMood) {
    var player: MediaPlayer? = null
    try {
      val rawResId = appContext.resources.getIdentifier(
        mood.soundAssetKey,
        "raw",
        appContext.packageName,
      )
      if (rawResId != 0) {
        val openedPlayer = MediaPlayer().also { mp ->
          player = mp
          mp.setAudioAttributes(
            AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
              .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
              .build()
          )
          mp.setOnCompletionListener { completed ->
            runCatching { completed.release() }
          }
          mp.setOnErrorListener { failed, _, _ ->
            runCatching { failed.release() }
            true
          }
          appContext.resources.openRawResourceFd(rawResId)?.use { afd ->
            mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
          } ?: throw IllegalStateException("Missing raw audio descriptor")
          mp.prepare()
          mp.start()
        }
        if (openedPlayer.isPlaying) {
          return
        }
        return
      }
      // Graceful non-crashing fallback chime when supplied raw cat audio assets are absent
      playSoftFallbackTone(mood)
    } catch (e: Exception) {
      runCatching { player?.release() }
      Log.w(TAG, "Mood audio skipped safely for ${mood.soundAssetKey}: ${e.message}")
      playSoftFallbackTone(mood)
    }
  }

  private fun playSoftFallbackTone(mood: CatMood) {
    try {
      val toneType = when (mood) {
        CatMood.HAPPY -> ToneGenerator.TONE_PROP_ACK
        CatMood.SAD -> ToneGenerator.TONE_PROP_BEEP2
        CatMood.TIRED -> ToneGenerator.TONE_SUP_PIP
        CatMood.BORED -> ToneGenerator.TONE_PROP_BEEP
        CatMood.ANGRY -> ToneGenerator.TONE_PROP_NACK
      }
      val generator = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 35)
      generator.startTone(toneType, 120)
      android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
        try {
          generator.release()
        } catch (_: Exception) {
        }
      }, 220L)
    } catch (_: Exception) {
      // Audio hardware unavailable; fail silently without crashing
    }
  }

  @Suppress("DEPRECATION")
  private fun getVibrator(): Vibrator? {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      val manager = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
      manager?.defaultVibrator
    } else {
      appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }
  }

  private companion object {
    const val TAG = "MoodFeedback"
    const val MESSAGE_SOUND_VOLUME = 0.85f
  }
}
