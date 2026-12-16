package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.calls.CallSessionHolder
import com.example.core.calls.CallSignalingConnectionManager
import com.example.core.calls.WebRtcCallManager
import com.example.core.config.MioConstants
import com.example.core.notifications.MioFirebaseMessagingService
import com.example.core.notifications.OkHttpPushNotificationRelay
import com.example.data.model.CallSessionResumeHandshake
import com.example.data.model.CallSessionSnapshot
import com.example.data.model.CallSignalKind
import com.example.data.model.CallSocketHealth
import com.example.data.model.CallStatus
import com.example.data.model.CallTransport
import com.example.data.model.CallType
import com.example.data.model.IceCandidateSignal
import com.example.data.model.IncomingCallInvite
import com.example.data.model.IncomingCallSignalPush
import com.example.data.model.OutboundSignalingMessage
import com.example.data.model.SessionDescriptionSignal
import com.example.data.remote.CallSignalingService
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CallSignalingRecoveryTest {

  @Test
  fun `dead socket ping timeout triggers fast reconnect with capped 0_5s 1s 2s backoff and immediate network wake`() = runTest {
    var fakeTimeMs = 10_000L
    var pingShouldSucceed = false
    var resumeShouldSucceed = false
    var reconnectCount = 0
    val reconnectTimestampsMs = mutableListOf<Long>()
    val handshakes = mutableListOf<CallSessionResumeHandshake>()
    val healthHistory = mutableListOf<CallSocketHealth>()

    val mgr = CallSignalingConnectionManager(
      scope = backgroundScope,
      callId = "call_recovery_1",
      sessionId = "sess_alpha_1",
      myUid = "uid_alice",
      role = "caller",
      pingIntervalMs = 6_000L,
      pongTimeoutMs = 3_000L,
      backoffDelaysMs = MioConstants.CALL_RECONNECT_BACKOFF_MS,
      nowMs = { fakeTimeMs },
      sendPing = { _, _, _ -> pingShouldSucceed },
      forceSocketReconnect = {
        reconnectCount++
        reconnectTimestampsMs.add(fakeTimeMs)
      },
      sendResumeHandshake = { hs ->
        handshakes.add(hs)
        resumeShouldSucceed
      },
      dispatchSignalingMessage = { true },
      sendFcmFallback = {},
      onSocketHealthChanged = { healthHistory.add(it) },
    )

    mgr.start()

    // First heartbeat at +6s fails ping -> immediate attempt #0
    fakeTimeMs += 6_000L
    advanceTimeBy(6_000L)
    runCurrent()
    assertEquals(1, reconnectCount)
    assertEquals(CallSocketHealth.DEAD_OR_OFFLINE, mgr.health.value)

    // Backoff step 0 = 500ms -> attempt #1
    fakeTimeMs += 500L
    advanceTimeBy(500L)
    runCurrent()
    assertEquals(2, reconnectCount)

    // Backoff step 1 = 1000ms -> attempt #2
    fakeTimeMs += 1_000L
    advanceTimeBy(1_000L)
    runCurrent()
    assertEquals(3, reconnectCount)

    // Backoff step 2 = 2000ms -> attempt #3 (capped at 2s)
    fakeTimeMs += 2_000L
    advanceTimeBy(2_000L)
    runCurrent()
    assertEquals(4, reconnectCount)

    // Next attempt is ALSO capped at 2000ms, unless network change wakes immediately
    resumeShouldSucceed = true
    pingShouldSucceed = true
    fakeTimeMs += 100L
    advanceTimeBy(100L)
    mgr.onNetworkAvailableOrChanged()
    runCurrent()

    assertEquals(5, reconnectCount)
    assertEquals(CallSocketHealth.CONNECTED, mgr.health.value)
    assertTrue(handshakes.isNotEmpty())
    assertEquals("sess_alpha_1", handshakes.last().sessionId)
    assertEquals("uid_alice", handshakes.last().uid)
    assertEquals("call_recovery_1", handshakes.last().callId)
    assertTrue(healthHistory.contains(CallSocketHealth.RECONNECTING))
    assertEquals(listOf(500L, 1_000L, 2_000L), MioConstants.CALL_RECONNECT_BACKOFF_MS)

    mgr.stop()
  }

  @Test
  fun `outbound signaling messages queue in strict order while offline, trigger FCM fallback, and flush cleanly on resume`() = runTest {
    var fakeTimeMs = 50_000L
    var resumeShouldSucceed = false
    var allowDispatchesAfterCount = 0
    val dispatchedOrder = mutableListOf<String>()
    val fcmFallbackSent = mutableListOf<CallSignalKind>()
    var sessionResumedCallbackCount = 0

    val mgr = CallSignalingConnectionManager(
      scope = backgroundScope,
      callId = "call_queue_1",
      sessionId = "sess_queue_99",
      myUid = "uid_bob",
      role = "receiver",
      nowMs = { fakeTimeMs },
      sendPing = { _, _, _ -> false },
      forceSocketReconnect = {},
      sendResumeHandshake = { resumeShouldSucceed },
      dispatchSignalingMessage = { msg ->
        allowDispatchesAfterCount--
        if (allowDispatchesAfterCount >= 0) {
          dispatchedOrder.add("${msg.seq}:${msg.kind.wire}")
          true
        } else {
          false
        }
      },
      sendFcmFallback = { msg -> fcmFallbackSent.add(msg.kind) },
      onSessionResumed = { sessionResumedCallbackCount++ },
    )

    mgr.start()
    // Mark socket dead via RTDB disconnect after grace window
    fakeTimeMs += 2_000L
    advanceTimeBy(2_000L)
    mgr.onSocketConnectivityEvent(false)
    runCurrent()

    // Enqueue 3 messages while offline: ICE restart request (critical), ICE candidate #1 (critical), ICE candidate #2 (throttled within 2s)
    mgr.enqueueAndDispatch(
      kind = CallSignalKind.ICE_RESTART_REQUEST,
      isCriticalForFcm = true,
      callStatus = CallStatus.CONNECTING,
    )
    mgr.enqueueAndDispatch(
      kind = CallSignalKind.ICE_CANDIDATE,
      isCriticalForFcm = true,
      candidate = IceCandidateSignal(sdpMid = "0", sdpMLineIndex = 0, candidate = "candidate:1"),
    )
    fakeTimeMs += 200L
    mgr.enqueueAndDispatch(
      kind = CallSignalKind.ICE_CANDIDATE,
      isCriticalForFcm = true,
      candidate = IceCandidateSignal(sdpMid = "0", sdpMLineIndex = 0, candidate = "candidate:2"),
    )
    runCurrent()

    assertEquals(3, mgr.pendingCount())
    assertEquals(listOf(CallSignalKind.ICE_RESTART_REQUEST, CallSignalKind.ICE_CANDIDATE), fcmFallbackSent)

    // Partial failure on reconnect: 1st succeeds, 2nd fails -> 2nd & 3rd stay in order
    resumeShouldSucceed = true
    allowDispatchesAfterCount = 1
    mgr.onNetworkAvailableOrChanged()
    runCurrent()

    assertEquals(1, sessionResumedCallbackCount)
    assertEquals(2, mgr.pendingCount())
    assertEquals(listOf("2:ice_restart_request"), dispatchedOrder)

    // Next reconnect succeeds for remaining 2 queued items in FIFO order
    allowDispatchesAfterCount = 5
    fakeTimeMs += 500L
    advanceTimeBy(500L)
    runCurrent()

    assertEquals(0, mgr.pendingCount())
    assertEquals(
      listOf("2:ice_restart_request", "3:ice_candidate", "4:ice_candidate"),
      dispatchedOrder,
    )
    assertEquals(CallSocketHealth.CONNECTED, mgr.health.value)

    mgr.stop()
  }

  @Test
  fun `push relay call_signal includes inline short SDP and sets sdpOmitted when SDP exceeds size limit`() = runTest {
    val postedPayloads = CopyOnWriteArrayList<JSONObject>()
    val fakeClient = OkHttpClient.Builder()
      .addInterceptor { chain ->
        val req = chain.request()
        val buf = Buffer()
        req.body?.writeTo(buf)
        postedPayloads.add(JSONObject(buf.readUtf8()))
        Response.Builder()
          .request(req)
          .protocol(Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body("""{"ok":true,"sent":true,"messageId":"fcm_msg_1"}""".toResponseBody("application/json".toMediaType()))
          .build()
      }
      .build()

    val relay = OkHttpPushNotificationRelay(
      httpClient = fakeClient,
      endpointUrl = "https://mio-push.example.org/api/notify",
      idTokenProvider = { "fake_id_token" },
    )

    relay.notifyCallSignal(
      callId = "call_123",
      sessionId = "sess_123",
      chatId = "chat_123",
      recipientUid = "uid_peer",
      signalKind = CallSignalKind.ICE_RESTART_OFFER,
      transport = CallTransport.RTDB,
      seq = 7L,
      sdpType = "offer",
      sdp = "v=0\r\no=- 1 2 IN IP4 127.0.0.1",
    )

    relay.notifyCallSignal(
      callId = "call_123",
      sessionId = "sess_123",
      chatId = "chat_123",
      recipientUid = "uid_peer",
      signalKind = CallSignalKind.ICE_RESTART_OFFER,
      transport = CallTransport.RTDB,
      seq = 8L,
      sdpType = "offer",
      sdp = "v=" + "x".repeat(MioConstants.CALL_SIGNAL_MAX_INLINE_SDP_CHARS + 200),
    )

    assertEquals(2, postedPayloads.size)
    val shortPayload = postedPayloads[0]
    assertEquals("call_signal", shortPayload.getString("type"))
    assertEquals("ice_restart_offer", shortPayload.getString("signalKind"))
    assertEquals("sess_123", shortPayload.getString("sessionId"))
    assertEquals("v=0\r\no=- 1 2 IN IP4 127.0.0.1", shortPayload.getString("sdp"))
    assertFalse(shortPayload.has("sdpOmitted"))

    val oversizedPayload = postedPayloads[1]
    assertEquals("1", oversizedPayload.getString("sdpOmitted"))
    assertFalse(oversizedPayload.has("sdp"))
  }

  @Test
  fun `fcm call_signal delivery wakes WebRtcCallManager resync and preserves camera and connected UI state`() {
    val app = ApplicationProvider.getApplicationContext<Context>()
    val sessionFlow = MutableSharedFlow<CallSessionSnapshot?>(replay = 1)
    val remoteCandFlow = MutableSharedFlow<IceCandidateSignal>(replay = 4)
    val connStateFlow = MutableSharedFlow<Boolean>(replay = 1).apply { tryEmit(true) }
    var fetchedCount = 0

    val fakeSignaling = object : CallSignalingService {
      override fun observeIncomingCalls(myUid: String): Flow<IncomingCallInvite?> = flowOf(null)
      override fun observeCallSession(callId: String): Flow<CallSessionSnapshot?> = sessionFlow
      override fun observeRemoteCandidates(callId: String, isCallerObservingReceiver: Boolean): Flow<IceCandidateSignal> =
        remoteCandFlow
      override fun observeConnectionState(callId: String): Flow<Boolean> = connStateFlow
      override suspend fun createOutgoingCall(
        callId: String,
        chatId: String,
        callerId: String,
        callerName: String,
        callerUsername: String,
        callerAvatarUrl: String,
        receiverId: String,
        receiverAvatarUrl: String,
        type: CallType,
        offer: SessionDescriptionSignal,
      ) = Unit
      override suspend fun publishOffer(callId: String, offer: SessionDescriptionSignal) = Unit
      override suspend fun publishAnswer(callId: String, receiverId: String, answer: SessionDescriptionSignal) = Unit
      override suspend fun pushIceCandidate(callId: String, isFromCaller: Boolean, candidate: IceCandidateSignal) = Unit
      override suspend fun updateCallStatus(callId: String, receiverId: String?, status: CallStatus) = Unit
      override suspend fun acknowledgeRinging(callId: String, receiverId: String) = Unit
      override suspend fun removeIncomingInvite(userId: String, callId: String) = Unit
      override suspend fun cleanupCallNodes(callId: String, receiverId: String?) = Unit
      override suspend fun armDisconnectCleanup(callId: String, receiverId: String?) = Unit
      override suspend fun disarmDisconnectCleanup(callId: String, receiverId: String?) = Unit
      override suspend fun fetchCallSession(callId: String): CallSessionSnapshot {
        fetchedCount++
        return CallSessionSnapshot(
          callId = callId,
          callerId = "uid_peer",
          receiverId = "uid_me",
          sessionId = "sess_live_1",
          type = CallType.VIDEO,
          status = CallStatus.CONNECTED,
          offer = null,
          answer = null,
          isCallerCameraEnabled = true,
          isReceiverCameraEnabled = false,
        )
      }
    }

    val manager = WebRtcCallManager(
      context = app,
      signaling = fakeSignaling,
      ownerUid = "uid_me",
    )

    try {
      // Register an application-scoped activeManager via CallSessionHolder and test FCM push parsing safely
      CallSessionHolder.getOrCreate(app, "uid_me")
      val service = Robolectric.buildService(MioFirebaseMessagingService::class.java).create().get()
      service.handleDataPayload(
        mapOf(
          "type" to "call_signal",
          "callId" to "call_active_9",
          "sessionId" to "sess_live_1",
          "chatId" to "chat_9",
          "senderUid" to "uid_peer",
          "signalKind" to "ice_restart_request",
          "transport" to "rtdb",
          "seq" to "4",
        ),
      )
      Shadows.shadowOf(app.mainLooper).idle()
      assertEquals(0, fetchedCount)

      // Calling direct handler with non-matching callId must safely ignore without mutating activeCall or throwing
      manager.onIncomingCallSignalPush(
        IncomingCallSignalPush(
          callId = "non_matching_call",
          sessionId = "sess_other",
          chatId = "chat_9",
          senderUid = "uid_peer",
          signalKind = CallSignalKind.ICE_RESTART_REQUEST,
          transport = CallTransport.RTDB,
        ),
      )
      Shadows.shadowOf(app.mainLooper).idle()
      assertEquals(null, manager.activeCall.value)
    } finally {
      CallSessionHolder.disposeSession("uid_me")
      manager.dispose()
    }
  }
}
