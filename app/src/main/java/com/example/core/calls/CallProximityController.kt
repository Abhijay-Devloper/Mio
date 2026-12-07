package com.example.core.calls

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.PowerManager
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.min

/**
 * Monitors the device's IR proximity sensor and holds PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK
 * during active voice calls on the earpiece so the screen and touch digitizer automatically turn
 * off when held to the ear and turn back on when moved away.
 */
class CallProximityController(context: Context) {

  private val appContext = context.applicationContext
  private val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
  private val sensorManager = appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
  private val proximitySensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_PROXIMITY)

  val isHardwareProximityWakeLockSupported: Boolean = runCatching {
    powerManager?.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK) == true
  }.getOrDefault(false)

  private val _isNearEar = MutableStateFlow(false)
  val isNearEar: StateFlow<Boolean> = _isNearEar.asStateFlow()

  private var proximityWakeLock: PowerManager.WakeLock? = null
  private var isActive = false

  private val sensorListener = object : SensorEventListener {
    override fun onSensorChanged(event: SensorEvent?) {
      val sensor = event?.sensor ?: return
      if (sensor.type != Sensor.TYPE_PROXIMITY) return
      val distance = event.values.firstOrNull() ?: return
      val maxRange = sensor.maximumRange.takeIf { it > 0f } ?: PROXIMITY_THRESHOLD_CM
      val threshold = min(maxRange, PROXIMITY_THRESHOLD_CM)
      val near = distance < threshold
      if (_isNearEar.value != near) {
        _isNearEar.value = near
      }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
  }

  @SuppressLint("WakelockTimeout")
  fun setActive(enabled: Boolean) {
    if (enabled == isActive) return
    isActive = enabled

    if (enabled) {
      if (proximitySensor != null) {
        runCatching {
          sensorManager?.registerListener(
            sensorListener,
            proximitySensor,
            SensorManager.SENSOR_DELAY_NORMAL,
          )
        }.onFailure { err ->
          Log.w(TAG, "Unable to register proximity sensor: ${err.javaClass.simpleName}")
        }
      }

      if (isHardwareProximityWakeLockSupported) {
        runCatching {
          val lock = proximityWakeLock ?: powerManager?.newWakeLock(
            PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK,
            WAKE_LOCK_TAG,
          )?.apply {
            setReferenceCounted(false)
          }
          proximityWakeLock = lock
          if (lock != null && !lock.isHeld) {
            lock.acquire(PROXIMITY_LEASE_MS)
          }
        }.onFailure { err ->
          Log.w(TAG, "Unable to acquire proximity screen-off wake lock: ${err.javaClass.simpleName}")
        }
      }
    } else {
      runCatching {
        sensorManager?.unregisterListener(sensorListener)
      }
      _isNearEar.value = false
      runCatching {
        val lock = proximityWakeLock
        if (lock?.isHeld == true) {
          lock.release(PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY)
        }
      }.onFailure { err ->
        Log.w(TAG, "Unable to release proximity wake lock: ${err.javaClass.simpleName}")
      }
    }
  }

  fun release() {
    setActive(false)
    proximityWakeLock = null
  }

  private companion object {
    const val TAG = "MioCallProximity"
    const val WAKE_LOCK_TAG = "Mio:ProximityScreenOffWakeLock"
    const val PROXIMITY_THRESHOLD_CM = 5.0f
    const val PROXIMITY_LEASE_MS = 12 * 60 * 60 * 1000L
  }
}
