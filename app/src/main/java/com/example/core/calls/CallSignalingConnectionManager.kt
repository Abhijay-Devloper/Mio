package com.example.core.calls

import android.util.Log
import com.example.core.config.MioConstants
import com.example.data.model.CallSessionResumeHandshake
import com.example.data.model.CallSignalKind
import com.example.data.model.CallSocketHealth
import com.example.data.model.OutboundSignalingMessage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicLong

/**
 * Monitors call signaling socket liveness via ~6s ping/pong heartbeats, performs
 * rapid 0.5s/1s/2s capped reconnects on ping timeouts or Android network/transport
 * changes, sends lightweight session resume handshakes without re-auth, queues
 * outbound signaling payloads in strict FIFO order while disconnected, and triggers
 * FCM fallback for critical payloads when the socket is unavailable.
 */
class CallSignalingConnectionManager(
  private val scope: CoroutineScope,
  private val callId: String,
  private val sessionId: String,
  private val myUid: String,
  private val role: String,
  private val pingIntervalMs: Long = MioConstants.CALL_SOCKET_PING_INTERVAL_MS,
  private val pongTimeoutMs: Long = MioConstants.CALL_SOCKET_PONG_TIMEOUT_MS,
  private val backoffDelaysMs: List<Long> = MioConstants.CALL_RECONNECT_BACKOFF_MS,
  private val maxQueueSize: Int = MioConstants.CALL_SIGNAL_MAX_QUEUE_SIZE,
  private val fcmCandidateThrottleMs: Long = MioConstants.CALL_SIGNAL_FCM_CANDIDATE_THROTTLE_MS,
  private val nowMs: () -> Long = { System.currentTimeMillis() },
  private val delayFn: suspend (Long) -> Unit = { ms -> kotlinx.coroutines.delay(ms) },
  private val sendPing: suspend (callId: String, uid: String, pingId: String) -> Boolean,
  private val forceSocketReconnect: suspend () -> Unit,
  private val sendResumeHandshake: suspend (CallSessionResumeHandshake) -> Boolean,
  private val dispatchSignalingMessage: suspend (OutboundSignalingMessage) -> Boolean,
  private val sendFcmFallback: suspend (OutboundSignalingMessage) -> Unit,
  private val onSessionResumed: suspend () -> Unit = {},
  private val onSocketHealthChanged: (CallSocketHealth) -> Unit = {},
) {

  private val _health = MutableStateFlow(CallSocketHealth.CONNECTED)
  val health: StateFlow<CallSocketHealth> = _health.asStateFlow()

  private val queueMutex = Mutex()
  private val flushMutex = Mutex()
  private val outboundQueue = ArrayDeque<OutboundSignalingMessage>()
  private val fcmFallbackLock = Any()

  private val seqCounter = AtomicLong(0L)
  private val pingCounter = AtomicLong(0L)

  private val reconnectLock = Any()
  private var reconnectJob: Job? = null
  private var heartbeatJob: Job? = null
  private var reconnectWakeSignal: CompletableDeferred<Unit>? = null
  private var resetBackoffRequested = false

  @Volatile
  private var stopped = false

  @Volatile
  private var networkAvailable = true

  @Volatile
  private var hasSeenRtdbConnected = false

  @Volatile
  private var startedAtMs = 0L

  private var lastCandidateFcmSentAtMs = 0L

  fun start() {
    if (stopped) return
    if (heartbeatJob?.isActive == true) return
    startedAtMs = nowMs()
    heartbeatJob = scope.launch {
      while (isActive && !stopped) {
        delayFn(pingIntervalMs)
        if (stopped) break

        val currentHealth = _health.value
        if (!networkAvailable || currentHealth == CallSocketHealth.DEAD_OR_OFFLINE || currentHealth == CallSocketHealth.RECONNECTING) {
          if (networkAvailable && reconnectJob?.isActive != true) {
            triggerReconnect("heartbeat_recover")
          }
          continue
        }

        updateHealth(CallSocketHealth.PROBING)
        val pingId = "p_${pingCounter.incrementAndGet()}"
        val pongOk = runCatching {
          withTimeoutOrNull(pongTimeoutMs) {
            sendPing(callId, myUid, pingId)
          } == true
        }.getOrDefault(false)

        if (stopped) break

        if (pongOk) {
          updateHealth(CallSocketHealth.CONNECTED)
          if (pendingCount() > 0) {
            flushQueue()
          }
        } else {
          Log.w(TAG, "Call socket ping timeout ($pingId); marking dead and reconnecting")
          updateHealth(CallSocketHealth.DEAD_OR_OFFLINE)
          triggerReconnect("ping_timeout")
        }
      }
    }
  }

  fun onSocketConnectivityEvent(isConnected: Boolean) {
    if (stopped) return
    if (isConnected) {
      hasSeenRtdbConnected = true
      synchronized(reconnectLock) {
        reconnectWakeSignal?.complete(Unit)
      }
      if (_health.value != CallSocketHealth.CONNECTED && reconnectJob?.isActive != true) {
        triggerReconnect("socket_reconnected")
      }
      return
    }

    // Allow RTDB's initial connection handshake to finish without a spurious reconnect in the first 1.5s
    val withinInitialGrace = !hasSeenRtdbConnected && (nowMs() - startedAtMs) < INITIAL_CONNECT_GRACE_MS
    if (withinInitialGrace && _health.value == CallSocketHealth.CONNECTED) {
      return
    }
    updateHealth(CallSocketHealth.DEAD_OR_OFFLINE)
    triggerReconnect("socket_disconnected")
  }

  fun onNetworkLost() {
    if (stopped) return
    networkAvailable = false
    updateHealth(CallSocketHealth.DEAD_OR_OFFLINE)
  }

  fun onNetworkAvailableOrChanged() {
    if (stopped) return
    networkAvailable = true
    triggerReconnect(reason = "network_transport_changed", resetBackoff = true)
  }

  fun triggerImmediateReconnect(reason: String, resetBackoff: Boolean = true) {
    if (stopped) return
    triggerReconnect(reason = reason, resetBackoff = resetBackoff)
  }

  suspend fun enqueueAndDispatch(
    kind: CallSignalKind,
    isCriticalForFcm: Boolean,
    offer: com.example.data.model.SessionDescriptionSignal? = null,
    answer: com.example.data.model.SessionDescriptionSignal? = null,
    candidate: com.example.data.model.IceCandidateSignal? = null,
    isFromCaller: Boolean = false,
    receiverId: String? = null,
    callStatus: com.example.data.model.CallStatus? = null,
    cameraEnabled: Boolean? = null,
  ) {
    if (stopped) return
    val message = OutboundSignalingMessage(
      seq = seqCounter.incrementAndGet(),
      callId = callId,
      sessionId = sessionId,
      kind = kind,
      isCriticalForFcm = isCriticalForFcm,
      offer = offer,
      answer = answer,
      candidate = candidate,
      isFromCaller = isFromCaller,
      receiverId = receiverId,
      callStatus = callStatus,
      cameraEnabled = cameraEnabled,
    )

    queueMutex.withLock {
      trimQueueIfNeededLocked()
      outboundQueue.addLast(message)
    }

    val canTryDirect = networkAvailable &&
      (_health.value == CallSocketHealth.CONNECTED || _health.value == CallSocketHealth.PROBING)
    if (!canTryDirect) {
      maybeDispatchFcmFallback(message)
      triggerReconnect("queued_while_offline")
      return
    }

    flushQueue()
  }

  suspend fun flushQueue() {
    if (stopped) return
    flushMutex.withLock {
      while (!stopped) {
        val canSend = networkAvailable &&
          (_health.value == CallSocketHealth.CONNECTED || _health.value == CallSocketHealth.PROBING)
        if (!canSend) break

        val next = queueMutex.withLock { outboundQueue.firstOrNull() } ?: break
        val sent = runCatching {
          withTimeoutOrNull(pongTimeoutMs) {
            dispatchSignalingMessage(next)
          } == true
        }.getOrDefault(false)

        if (sent) {
          queueMutex.withLock {
            if (outboundQueue.firstOrNull()?.seq == next.seq) {
              outboundQueue.removeFirst()
            }
          }
        } else {
          Log.w(TAG, "Signaling dispatch failed for seq=${next.seq} kind=${next.kind.wire}; keeping ordered queue")
          updateHealth(CallSocketHealth.DEAD_OR_OFFLINE)
          maybeDispatchFcmFallback(next)
          triggerReconnect("dispatch_failed_${next.kind.wire}")
          break
        }
      }
    }
  }

  suspend fun pendingCount(): Int = queueMutex.withLock { outboundQueue.size }

  suspend fun snapshotQueue(): List<OutboundSignalingMessage> = queueMutex.withLock { outboundQueue.toList() }

  fun stop() {
    stopped = true
    heartbeatJob?.cancel()
    heartbeatJob = null
    synchronized(reconnectLock) {
      reconnectWakeSignal?.cancel()
      reconnectWakeSignal = null
      reconnectJob?.cancel()
      reconnectJob = null
    }
  }

  private fun triggerReconnect(reason: String, resetBackoff: Boolean = false) {
    if (stopped) return
    synchronized(reconnectLock) {
      if (resetBackoff) {
        resetBackoffRequested = true
        reconnectWakeSignal?.complete(Unit)
      }
      if (reconnectJob?.isActive == true) {
        return
      }
      reconnectJob = scope.launch {
        var attempt = 0
        while (isActive && !stopped) {
          val shouldReset = synchronized(reconnectLock) {
            val flag = resetBackoffRequested
            resetBackoffRequested = false
            flag
          }
          if (shouldReset) {
            attempt = 0
          }

          updateHealth(CallSocketHealth.RECONNECTING)
          Log.i(TAG, "Reconnecting call signaling socket (reason=$reason, attempt=$attempt)")
          runCatching { forceSocketReconnect() }

          val handshake = CallSessionResumeHandshake(
            uid = myUid,
            callId = callId,
            sessionId = sessionId,
            role = role,
            seq = seqCounter.incrementAndGet(),
            resumedAtMs = nowMs(),
          )
          val resumed = runCatching {
            withTimeoutOrNull(pongTimeoutMs) {
              sendResumeHandshake(handshake)
            } == true
          }.getOrDefault(false)

          if (resumed && !stopped) {
            updateHealth(CallSocketHealth.CONNECTED)
            runCatching { onSessionResumed() }
            flushQueue()
            if (_health.value == CallSocketHealth.CONNECTED || stopped) {
              break
            }
          }

          if (stopped) break
          updateHealth(CallSocketHealth.DEAD_OR_OFFLINE)

          val waitMs = if (!networkAvailable && attempt >= backoffDelaysMs.size) {
            OFFLINE_IDLE_POLL_MS
          } else {
            val baseDelays = backoffDelaysMs.ifEmpty { DEFAULT_BACKOFF_MS }
            baseDelays[attempt.coerceAtMost(baseDelays.lastIndex)]
          }
          attempt++

          val wake = CompletableDeferred<Unit>()
          synchronized(reconnectLock) {
            reconnectWakeSignal = wake
          }
          withTimeoutOrNull(waitMs) {
            wake.await()
          }
          synchronized(reconnectLock) {
            if (reconnectWakeSignal === wake) {
              reconnectWakeSignal = null
            }
          }
        }
      }
    }
  }

  private fun maybeDispatchFcmFallback(message: OutboundSignalingMessage) {
    if (!message.isCriticalForFcm || !message.kind.isFcmDeliverable) return
    if (message.kind == CallSignalKind.ICE_CANDIDATE) {
      val now = nowMs()
      val allowed = synchronized(fcmFallbackLock) {
        if ((now - lastCandidateFcmSentAtMs) >= fcmCandidateThrottleMs) {
          lastCandidateFcmSentAtMs = now
          true
        } else {
          false
        }
      }
      if (!allowed) return
    }
    scope.launch {
      runCatching { sendFcmFallback(message) }
        .onFailure { err ->
          Log.w(TAG, "FCM fallback send skipped: ${err.javaClass.simpleName}")
        }
    }
  }

  private fun trimQueueIfNeededLocked() {
    while (outboundQueue.size >= maxQueueSize) {
      val removableIndex = outboundQueue.indexOfFirst {
        it.kind == CallSignalKind.ICE_CANDIDATE || it.kind == CallSignalKind.CAMERA_STATE
      }
      if (removableIndex >= 0) {
        outboundQueue.removeAt(removableIndex)
      } else {
        outboundQueue.removeFirstOrNull()
      }
    }
  }

  private fun updateHealth(newHealth: CallSocketHealth) {
    if (_health.value != newHealth) {
      _health.value = newHealth
      onSocketHealthChanged(newHealth)
    }
  }

  private companion object {
    const val TAG = "MioCallSocket"
    const val INITIAL_CONNECT_GRACE_MS = 1_500L
    const val OFFLINE_IDLE_POLL_MS = 10_000L
    val DEFAULT_BACKOFF_MS = listOf(500L, 1_000L, 2_000L)
  }
}
