package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.config.CatMood
import com.example.core.crypto.DeviceKeyProtector
import com.example.core.crypto.EcdhAesCryptoService
import com.example.core.feedback.MoodFeedbackManager
import com.example.data.remote.MeteredIceServerProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

  private class InMemoryTestProtector : DeviceKeyProtector {
    private val keys = mutableMapOf<String, ByteArray>()

    override fun wrap(alias: String, plainKeyBytes: ByteArray): String {
      keys.putIfAbsent(alias, ByteArray(plainKeyBytes.size) { idx -> (idx * 31 + 7).toByte() })
      val masked = ByteArray(plainKeyBytes.size) { idx ->
        (plainKeyBytes[idx].toInt() xor 0x5A).toByte()
      }
      return "ak2:testiv:${Base64.getEncoder().encodeToString(masked)}"
    }

    override fun unwrap(alias: String, wrappedPayload: String): ByteArray {
      val b64 = wrappedPayload.substringAfter("ak2:testiv:")
      val masked = Base64.getDecoder().decode(b64)
      return ByteArray(masked.size) { idx ->
        (masked[idx].toInt() xor 0x5A).toByte()
      }
    }

    override fun deleteKey(alias: String) {
      keys.remove(alias)
    }
  }

  @Test
  fun `read app name from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Mio", appName)
  }

  @Test
  fun `ecdh aes crypto encrypts decrypts and isolates wrong peer key`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val aliceCrypto = EcdhAesCryptoService(context, InMemoryTestProtector())
    val bobCrypto = EcdhAesCryptoService(context, InMemoryTestProtector())
    val eveCrypto = EcdhAesCryptoService(context, InMemoryTestProtector())

    val alicePub = aliceCrypto.ensureKeyPair("alice_test_uid")
    val bobPub = bobCrypto.ensureKeyPair("bob_test_uid")
    eveCrypto.ensureKeyPair("eve_test_uid")

    val secretText = "Goodnight, my favorite person"
    val encrypted1 = aliceCrypto.encrypt(secretText, bobPub, "alice_test_uid")
    val encrypted2 = aliceCrypto.encrypt(secretText, bobPub, "alice_test_uid")

    // Fresh random IV/nonce per message produces distinct ciphertexts
    assertNotEquals(encrypted1.nonce, encrypted2.nonce)
    assertNotEquals(encrypted1.ciphertext, encrypted2.ciphertext)
    assertTrue(!encrypted1.ciphertext.contains("Goodnight"))

    val decryptedByBob = bobCrypto.decrypt(
      ciphertextBase64 = encrypted1.ciphertext,
      nonceBase64 = encrypted1.nonce,
      peerPublicKeyBase64 = alicePub,
      myUid = "bob_test_uid",
    )
    assertEquals(secretText, decryptedByBob)

    try {
      eveCrypto.decrypt(
        ciphertextBase64 = encrypted1.ciphertext,
        nonceBase64 = encrypted1.nonce,
        peerPublicKeyBase64 = alicePub,
        myUid = "eve_test_uid",
      )
      fail("Expected decryption with wrong private key to fail")
    } catch (_: Exception) {
      // Expected AEAD authentication failure
    } finally {
      aliceCrypto.clearKeys("alice_test_uid")
      bobCrypto.clearKeys("bob_test_uid")
      eveCrypto.clearKeys("eve_test_uid")
    }
  }

  @Test
  fun `missing mood cat audio files never crash feedback manager`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val manager = MoodFeedbackManager(context)
    for (mood in CatMood.entries) {
      manager.triggerMoodFeedback(mood = mood, hapticsEnabled = true, soundsEnabled = true)
    }
    manager.playLightTick()
  }

  @Test
  fun `firestore exception maps to debug code in debug and friendly message in release`() {
    val permDenied = com.google.firebase.firestore.FirebaseFirestoreException(
      "PERMISSION_DENIED at /databases/secret/documents/chats/abc",
      com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED,
    )
    val debugMsg = com.example.data.remote.toHumanMessage(permDenied, "Fallback", includeDebugCode = true)
    assertTrue(!debugMsg.contains("/databases"))
    assertEquals("That action isn't available right now. [PERMISSION_DENIED]", debugMsg)

    val releaseMsg = com.example.data.remote.toHumanMessage(permDenied, "Fallback", includeDebugCode = false)
    assertTrue(!releaseMsg.contains("PERMISSION_DENIED"))
    assertTrue(!releaseMsg.contains("/databases"))
    assertEquals("That action isn't available right now.", releaseMsg)
  }

  @Test
  fun `opening intro 16x9 video raw resource is bundled and readable`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    context.resources.openRawResourceFd(R.raw.mio_intro).use { afd ->
      assertTrue(afd.length > 0L)
    }
  }

  @Test
  fun `metered ice server parser preserves stun p2p priority and turn credentials`() = runBlocking {
    val provider = MeteredIceServerProvider()
    val meteredJson = """
      {
        "servers": [
          {"urls": "stun:stun.relay.metered.ca:80"},
          {"urls": "turn:global.relay.metered.ca:80", "username": "u1", "credential": "p1"},
          {"urls": ["turns:global.relay.metered.ca:443?transport=tcp"], "username": "u1", "credential": "p1"}
        ]
      }
    """.trimIndent()
    val parsed = provider.parseIceServerJson(meteredJson)
    assertEquals(3, parsed.size)
    assertEquals("u1", parsed[1].username)
    assertEquals("p1", parsed[1].password)
    assertTrue(parsed[2].urls.contains("turns:global.relay.metered.ca:443?transport=tcp"))

    val built = provider.buildIceServers()
    assertTrue(built.size >= 2)
    assertTrue(built[0].urls.contains("stun:stun.l.google.com:19302"))
    assertTrue(built[1].urls.contains("stun:stun1.l.google.com:19302"))
  }

  @Test
  fun `call session holder tracks minimized state across screens`() {
    com.example.core.calls.CallSessionHolder.setMinimized(false)
    assertEquals(false, com.example.core.calls.CallSessionHolder.isCallMinimized.value)

    com.example.core.calls.CallSessionHolder.setMinimized(true)
    assertEquals(true, com.example.core.calls.CallSessionHolder.isCallMinimized.value)

    com.example.core.calls.CallSessionHolder.setMinimized(false)
    assertEquals(false, com.example.core.calls.CallSessionHolder.isCallMinimized.value)
  }

  @Test
  fun `call foreground service binds cleanly and handles task removal`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val controller = org.robolectric.Robolectric.buildService(
      com.example.core.calls.MioCallForegroundService::class.java,
    ).create()
    val service = controller.get()
    val binder = service.onBind(android.content.Intent(app, com.example.core.calls.MioCallForegroundService::class.java))
    assertTrue(binder is com.example.core.calls.MioCallForegroundService.LocalBinder)

    service.onTaskRemoved(android.content.Intent(android.content.Intent.ACTION_MAIN))
    controller.destroy()
  }

  @Test
  fun `call audio controller switches loudspeaker and overnight thresholds tolerate brief pauses`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val audioManager = app.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
    val controller = com.example.core.calls.CallAudioController(app)

    controller.startCallAudio(speakerOn = true)
    assertEquals(android.media.AudioManager.MODE_IN_COMMUNICATION, audioManager.mode)

    controller.setSpeakerphone(false)
    controller.setSpeakerphone(true)
    controller.reapplyDesiredSpeakerphone()
    controller.restore()

    assertTrue(com.example.core.config.MioConstants.CALL_DISCONNECT_GRACE_MS >= 30_000L)
    assertTrue(com.example.core.config.MioConstants.CALL_MEDIA_STALL_POLLS >= 15)
  }

  @Test
  fun `local moments room dao inserts observes and deletes per user`() = runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val db = androidx.room.Room.inMemoryDatabaseBuilder(
      app,
      com.example.data.local.MioDatabase::class.java,
    ).allowMainThreadQueries().build()

    try {
      val dao = db.localMomentDao()
      val older = com.example.data.local.LocalMomentEntity(
        id = "m1",
        ownerUid = "user_a",
        imagePath = "/tmp/m1.jpg",
        caption = "Coffee walk",
        createdAtMs = 1_000L,
      )
      val newer = com.example.data.local.LocalMomentEntity(
        id = "m2",
        ownerUid = "user_a",
        imagePath = "/tmp/m2.jpg",
        caption = "Sunset",
        createdAtMs = 2_000L,
      )
      val otherUser = com.example.data.local.LocalMomentEntity(
        id = "m3",
        ownerUid = "user_b",
        imagePath = "/tmp/m3.jpg",
        caption = "Other",
        createdAtMs = 3_000L,
      )

      dao.insert(older)
      dao.insert(newer)
      dao.insert(otherUser)

      val userAMoments = dao.getAllForUser("user_a")
      assertEquals(2, userAMoments.size)

      dao.deleteById("m1", "user_a")
      assertEquals(1, dao.getAllForUser("user_a").size)
      assertEquals(1, dao.getAllForUser("user_b").size)

      dao.deleteAllForUser("user_a")
      assertEquals(0, dao.getAllForUser("user_a").size)
      assertEquals(1, dao.getAllForUser("user_b").size)
    } finally {
      db.close()
    }
  }

  @Test
  fun `call session holder tracks remote call ended signal`() {
    com.example.core.calls.CallSessionHolder.notifyRemoteCallEnded("call_end_99")
    assertEquals("call_end_99", com.example.core.calls.CallSessionHolder.remoteEndedCallId.value)
    com.example.core.calls.CallSessionHolder.consumeRemoteEndedCallId()
    assertEquals(null, com.example.core.calls.CallSessionHolder.remoteEndedCallId.value)
  }

  @Test
  fun `notification helper creates channels and call style ongoing notification`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    com.example.core.notifications.MioNotificationHelper.ensureChannels(app)
    val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
    assertTrue(nm.getNotificationChannel(com.example.core.notifications.MioNotificationHelper.CHANNEL_MESSAGES) != null)
    assertTrue(nm.getNotificationChannel(com.example.core.notifications.MioNotificationHelper.CHANNEL_INCOMING_CALLS) != null)
    assertTrue(nm.getNotificationChannel(com.example.core.notifications.MioNotificationHelper.CHANNEL_ONGOING_CALLS) != null)
    assertTrue(nm.getNotificationChannel(com.example.core.notifications.MioNotificationHelper.CHANNEL_DIAGNOSTICS) != null)

    val notification = com.example.core.notifications.MioNotificationHelper.buildOngoingCallNotification(
      context = app,
      peerName = "Partner",
      statusLabel = "In call",
      isConnected = true,
      connectedAtMs = System.currentTimeMillis() - 5_000L,
    )
    assertEquals(android.app.Notification.CATEGORY_CALL, notification.category)
    assertTrue((notification.flags and android.app.Notification.FLAG_ONGOING_EVENT) != 0)
  }

  @Test
  fun `fcm data push posts incoming call and message notifications cleanly without plaintext`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val shadowApp = org.robolectric.Shadows.shadowOf(app)
    shadowApp.grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
    val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
    val shadowNm = org.robolectric.Shadows.shadowOf(nm)

    val service = org.robolectric.Robolectric.setupService(
      com.example.core.notifications.MioFirebaseMessagingService::class.java,
    )

    com.example.core.notifications.ActiveChatTracker.setAppForegrounded(false)
    service.handleDataPayload(
      mapOf(
        "type" to "new_message",
        "chatId" to "uid1_uid2",
        "senderUid" to "uid2",
        "senderName" to "Partner",
        "messageKind" to "mood",
        "moodId" to "happy",
      ),
    )
    assertTrue(shadowNm.allNotifications.isNotEmpty())

    service.handleDataPayload(
      mapOf(
        "type" to "incoming_call",
        "callId" to "call_push_1",
        "chatId" to "uid1_uid2",
        "callerId" to "uid2",
        "callerName" to "Partner",
        "callType" to "audio",
        "createdAtMs" to System.currentTimeMillis().toString(),
      ),
    )
    assertTrue(
      shadowNm.getNotification(com.example.core.notifications.MioNotificationHelper.INCOMING_CALL_NOTIFICATION_ID) != null,
    )

    // call_ended cancels the incoming call notification cleanly
    service.handleDataPayload(
      mapOf(
        "type" to "call_ended",
        "callId" to "call_push_1",
      ),
    )
    assertEquals(
      null,
      shadowNm.getNotification(com.example.core.notifications.MioNotificationHelper.INCOMING_CALL_NOTIFICATION_ID),
    )
  }

  @Test
  fun `call action receiver parses incoming call extras for decline`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val invite = com.example.data.model.IncomingCallInvite(
      callId = "call_rx_1",
      chatId = "uid1_uid2",
      callerId = "uid2",
      callerName = "Partner",
      callerUsername = "partner",
      type = com.example.data.model.CallType.VIDEO,
      status = com.example.data.model.CallStatus.RINGING,
      createdAtMs = 123_456L,
      transport = com.example.data.model.CallTransport.FIRESTORE,
    )
    val declineIntent = com.example.core.calls.CallActionReceiver.declineIntent(app, invite)
    val parsed = com.example.core.notifications.MioNotificationHelper.parseIncomingCallInvite(declineIntent)
    assertEquals("call_rx_1", parsed?.callId)
    assertEquals("uid1_uid2", parsed?.chatId)
    assertEquals(com.example.data.model.CallType.VIDEO, parsed?.type)
    assertEquals(com.example.data.model.CallTransport.FIRESTORE, parsed?.transport)
  }
}
