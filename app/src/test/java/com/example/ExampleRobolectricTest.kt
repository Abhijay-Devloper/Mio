package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import com.example.core.config.CatMood
import com.example.core.crypto.DeviceKeyProtector
import com.example.core.crypto.EcdhAesCryptoService
import com.example.core.feedback.MoodFeedbackManager
import com.example.core.media.WebpImageCompressor
import com.example.data.remote.MeteredIceServerProvider
import com.example.ui.chats.cm
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.Base64
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @get:Rule
  val composeRule = createComposeRule()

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
  fun `call audio controller switches loudspeaker earpiece and overnight thresholds tolerate brief pauses`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val audioManager = app.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
    val controller = com.example.core.calls.CallAudioController(app)

    controller.startCallAudio(speakerOn = true)
    assertEquals(android.media.AudioManager.MODE_IN_COMMUNICATION, audioManager.mode)
    assertEquals(com.example.data.model.CallAudioRoute.SPEAKER, controller.audioState.value.activeRoute)

    controller.setAudioRoute(com.example.data.model.CallAudioRoute.EARPIECE)
    assertEquals(com.example.data.model.CallAudioRoute.EARPIECE, controller.audioState.value.activeRoute)

    controller.setAudioRoute(com.example.data.model.CallAudioRoute.SPEAKER)
    assertEquals(com.example.data.model.CallAudioRoute.SPEAKER, controller.audioState.value.activeRoute)

    controller.reapplyDesiredSpeakerphone()
    controller.restore()

    assertTrue(com.example.core.config.MioConstants.CALL_DISCONNECT_GRACE_MS >= 120_000L)
    assertTrue(com.example.core.config.MioConstants.CALL_MEDIA_STALL_POLLS >= 30)
    assertTrue(com.example.core.config.MioConstants.CALL_KEEPALIVE_INTERVAL_MS in 5_000L..30_000L)
    assertTrue(com.example.core.config.MioConstants.TURN_FETCH_TIMEOUT_MS >= 3_000L)
  }

  @Test
  fun `call proximity controller activates and releases cleanly`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val proximity = com.example.core.calls.CallProximityController(app)

    assertEquals(false, proximity.isNearEar.value)
    proximity.setActive(true)
    proximity.setActive(false)
    proximity.release()
    assertEquals(false, proximity.isNearEar.value)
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

  @Test
  fun `delete chat wipes room messages monotonically preserves watermark and clears notification`() = runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val shadowApp = org.robolectric.Shadows.shadowOf(app)
    shadowApp.grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
    val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
    val shadowNm = org.robolectric.Shadows.shadowOf(nm)

    val db = androidx.room.Room.inMemoryDatabaseBuilder(
      app,
      com.example.data.local.MioDatabase::class.java,
    ).allowMainThreadQueries().build()

    try {
      val msgDao = db.localMessageDao()
      msgDao.upsertAll(
        listOf(
          com.example.data.local.LocalMessageEntity(
            id = "m1",
            chatId = "chat_a",
            ownerUid = "user_1",
            senderUid = "user_1",
            recipientUid = "user_2",
            type = "text",
            textBody = "Secret 1",
            moodId = null,
            replyToMessageId = null,
            replyToSenderName = null,
            replyToSnippet = null,
            status = "sent",
            deletedForMe = false,
            deletedForEveryone = false,
            reactionsJson = "{}",
            timestampMs = 1_000L,
          ),
          com.example.data.local.LocalMessageEntity(
            id = "m2",
            chatId = "chat_b",
            ownerUid = "user_1",
            senderUid = "user_2",
            recipientUid = "user_1",
            type = "text",
            textBody = "Keep me",
            moodId = null,
            replyToMessageId = null,
            replyToSenderName = null,
            replyToSnippet = null,
            status = "read",
            deletedForMe = false,
            deletedForEveryone = false,
            reactionsJson = "{}",
            timestampMs = 2_000L,
          ),
        )
      )

      msgDao.deleteChatMessages("chat_a", "user_1")
      assertEquals(null, msgDao.getById("m1", "user_1"))
      assertTrue(msgDao.getById("m2", "user_1") != null)

      val prefs = com.example.data.local.MioPreferences(app)
      prefs.advanceChatClearedAt("user_1", "chat_a", 1_700_000_000_000L)
      prefs.advanceChatClearedAt("user_1", "chat_a", 1L)
      assertEquals(1_700_000_000_000L, prefs.getChatClearedAt("user_1", "chat_a"))

      com.example.core.notifications.MioNotificationHelper.showIncomingMessageNotification(
        context = app,
        chatId = "chat_a",
        senderName = "Partner",
        isMood = false,
        moodLabel = null,
      )
      assertTrue(shadowNm.allNotifications.isNotEmpty())
      com.example.core.notifications.MioNotificationHelper.cancelMessageNotification(app, "chat_a")
      assertEquals(0, shadowNm.allNotifications.size)
    } finally {
      db.close()
    }
  }

  @Test
  fun `cloudinary parser extracts valid https secure_url only and matches user config`() {
    assertEquals("mmx0gyph", com.example.core.config.MioConstants.CLOUDINARY_CLOUD_NAME)
    assertEquals("mio_imgbase", com.example.core.config.MioConstants.CLOUDINARY_UPLOAD_PRESET)
    assertEquals(
      "https://api.cloudinary.com/v1_1/mmx0gyph/image/upload",
      com.example.core.config.MioConstants.CLOUDINARY_UPLOAD_URL,
    )

    val validJson = """{"public_id":"abc","secure_url":"https://res.cloudinary.com/mmx0gyph/image/upload/v1700000/sample.jpg"}"""
    assertEquals(
      "https://res.cloudinary.com/mmx0gyph/image/upload/v1700000/sample.jpg",
      com.example.data.remote.CloudinaryImageUploader.parseCloudinarySecureUrl(validJson),
    )

    val httpJson = """{"secure_url":"http://res.cloudinary.com/mmx0gyph/image/upload/v1/sample.jpg"}"""
    assertEquals(null, com.example.data.remote.CloudinaryImageUploader.parseCloudinarySecureUrl(httpJson))

    val missingJson = """{"public_id":"abc"}"""
    assertEquals(null, com.example.data.remote.CloudinaryImageUploader.parseCloudinarySecureUrl(missingJson))
    assertEquals(null, com.example.data.remote.CloudinaryImageUploader.parseCloudinarySecureUrl(""))
  }

  @Test
  fun `webp compressor writes smaller cache file, respects max edge without upscaling, and cleans up`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val sourceFile = File(context.cacheDir, "test_large_photo.png")
    val largeBitmap = Bitmap.createBitmap(2400, 1800, Bitmap.Config.ARGB_8888).apply {
      eraseColor(Color.rgb(120, 40, 80))
    }
    FileOutputStream(sourceFile).use { out ->
      largeBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
    }
    largeBitmap.recycle()

    val result = WebpImageCompressor.prepareForUpload(
      context = context,
      uri = Uri.fromFile(sourceFile),
      baseFileName = "moment_test",
    )
    assertTrue(result.isSuccess)
    val prepared = result.getOrThrow()
    try {
      assertTrue(prepared.file.exists())
      assertTrue(prepared.isTemporaryCacheFile)
      assertTrue(prepared.finalSizeBytes > 0L)
      if (!prepared.usedFallback) {
        assertEquals("image/webp", prepared.mimeType)
        assertTrue(prepared.uploadFileName.endsWith(".webp"))
        assertTrue(prepared.finalSizeBytes < prepared.originalSizeBytes)
        val outBounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(prepared.file.absolutePath, outBounds)
        assertTrue(maxOf(outBounds.outWidth, outBounds.outHeight) <= 1440)
      }
    } finally {
      prepared.cleanup()
      sourceFile.delete()
    }
    assertFalse(prepared.file.exists())
  }

  @Test
  fun `webp compressor falls back to original file when image decode fails or output is not smaller`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val corruptFile = File(context.cacheDir, "test_corrupt_photo.jpg").apply {
      writeBytes(byteArrayOf(0x01, 0x02, 0x03, 0x04, 0x05))
    }

    val result = WebpImageCompressor.prepareForUpload(
      context = context,
      uri = Uri.fromFile(corruptFile),
      baseFileName = "avatar_fallback",
    )
    assertTrue(result.isSuccess)
    val prepared = result.getOrThrow()
    try {
      assertTrue(prepared.usedFallback)
      assertTrue(prepared.file.exists())
      assertEquals(corruptFile.length(), prepared.finalSizeBytes)
    } finally {
      prepared.cleanup()
      corruptFile.delete()
    }
    assertFalse(prepared.file.exists())

    // Verify API-level WebP format selection
    assertEquals(
      Bitmap.CompressFormat.WEBP_LOSSY,
      WebpImageCompressor.resolveWebpCompressFormat(Build.VERSION_CODES.R),
    )
    @Suppress("DEPRECATION")
    assertEquals(
      Bitmap.CompressFormat.WEBP,
      WebpImageCompressor.resolveWebpCompressFormat(Build.VERSION_CODES.Q),
    )
  }

  @Test
  fun `webp compressor falls back to original file when compressed webp is larger than or equal to original`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val cacheDir = File(context.cacheDir, "fallback_size_test").apply { mkdirs() }
    val tinyOriginal = File(cacheDir, "tiny_orig.png")
    val bmp = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply {
      eraseColor(Color.WHITE)
    }
    FileOutputStream(tinyOriginal).use { out ->
      bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
    }
    bmp.recycle()

    // Force an inflated compressed check by testing a tiny 1x1 file where WebP container overhead or >= check triggers if larger,
    // or verify strictly that if finalSizeBytes < originalSizeBytes it's WebP and if >= it's fallback.
    val prepared = WebpImageCompressor.compressOriginalFileWithFallback(
      originalFile = tinyOriginal,
      originalMimeType = "image/png",
      originalExtension = "png",
      cacheDir = cacheDir,
      baseFileName = "tiny_avatar",
      quality = 100,
    )
    try {
      assertTrue(prepared.file.exists())
      if (prepared.usedFallback) {
        assertEquals("image/png", prepared.mimeType)
        assertEquals("tiny_avatar.png", prepared.uploadFileName)
        assertEquals(tinyOriginal.length(), prepared.finalSizeBytes)
      } else {
        assertTrue(prepared.finalSizeBytes < prepared.originalSizeBytes)
        assertEquals("image/webp", prepared.mimeType)
      }
    } finally {
      prepared.cleanup()
      tinyOriginal.delete()
      cacheDir.deleteRecursively()
    }
  }

  @Test
  fun `cloudinary uploadImageFile uploads multipart file and returns secure_url`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val tempWebp = File(context.cacheDir, "sample_upload.webp").apply {
      writeBytes(byteArrayOf(0x52, 0x49, 0x46, 0x46, 0x00, 0x00, 0x00, 0x00, 0x57, 0x45, 0x42, 0x50))
    }
    var capturedUrl = ""
    var capturedContentType = ""
    val client = okhttp3.OkHttpClient.Builder()
      .addInterceptor { chain ->
        val req = chain.request()
        capturedUrl = req.url.toString()
        capturedContentType = req.body?.contentType()?.toString().orEmpty()
        okhttp3.Response.Builder()
          .request(req)
          .protocol(okhttp3.Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body(
            """{"secure_url":"https://res.cloudinary.com/mmx0gyph/image/upload/v1700000/moment.webp"}"""
              .toResponseBody("application/json".toMediaType())
          )
          .build()
      }
      .build()

    val uploader = com.example.data.remote.CloudinaryImageUploader(okHttpClient = client)
    try {
      val result = uploader.uploadImageFile(
        file = tempWebp,
        fileName = "moment_123.webp",
        mimeType = "image/webp",
      )
      assertTrue(result.isSuccess)
      assertEquals(
        "https://res.cloudinary.com/mmx0gyph/image/upload/v1700000/moment.webp",
        result.getOrNull(),
      )
      assertEquals("https://api.cloudinary.com/v1_1/mmx0gyph/image/upload", capturedUrl)
      assertTrue(capturedContentType.startsWith("multipart/form-data"))
    } finally {
      tempWebp.delete()
    }
  }

  @Test
  fun `chatListViewModel survives firestore errors in observeChats cleanup and stories without crashing`() {
    val app = ApplicationProvider.getApplicationContext<Context>()
    val throwingChatService = object : com.example.data.remote.ChatService {
      override fun observeChats(myUid: String) = kotlinx.coroutines.flow.flow<List<com.example.data.model.ChatThreadPreview>> {
        throw com.google.firebase.firestore.FirebaseFirestoreException(
          "Simulated startup permission race",
          com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED,
        )
      }

      override suspend fun cleanupExpiredRelayDocs(myUid: String) {
        throw IllegalStateException("Simulated cleanup error")
      }

      override fun observeChat(chatId: String, myUid: String) = kotlinx.coroutines.flow.flowOf<com.example.data.model.ChatThreadPreview?>(null)
      override fun observeMessages(chatId: String, myUid: String, partnerDisplayName: String, partnerPublicKey: String) =
        kotlinx.coroutines.flow.flowOf(emptyList<com.example.data.model.ChatMessage>())
      override suspend fun findUserByExactUsername(rawUsername: String, myUid: String) =
        Result.success<com.example.data.model.UsernameClaim?>(null)
      override suspend fun sendChatRequest(myProfile: com.example.data.model.UserProfile, target: com.example.data.model.UsernameClaim) =
        Result.success("chat_1")
      override suspend fun respondToChatRequest(chatId: String, accept: Boolean) = Result.success(Unit)
      override suspend fun sendMessage(chat: com.example.data.model.ChatThreadPreview, myProfile: com.example.data.model.UserProfile, content: com.example.data.model.MessageContent, replyQuote: com.example.data.model.ReplyQuote?) =
        Result.success(Unit)
      override suspend fun retryFailedMessage(chat: com.example.data.model.ChatThreadPreview, myProfile: com.example.data.model.UserProfile, messageId: String) =
        Result.success(Unit)
      override suspend fun markChatAsRead(
        chatId: String,
        myUid: String,
        unreadMessageIds: List<String>,
        updateLastMessagePreviewStatus: Boolean,
        sendReadReceipt: Boolean,
      ) = Unit
      override suspend fun syncOutgoingReceiptStatus(
        chatId: String,
        myUid: String,
        lastMessageStatus: com.example.data.model.MessageStatus?,
        lastMessageTimeMs: Long,
        partnerLastReadAtMs: Long,
        partnerRepliedAtMs: Long,
        partnerLastDeliveredMessageId: String,
        partnerLastReadMessageId: String,
      ) = Unit
      override suspend fun setTyping(chatId: String, myUid: String, typing: Boolean) = Unit
      override suspend fun acknowledgeIncomingDelivery(chatId: String, myUid: String, partnerPublicKey: String) = Unit
      override suspend fun toggleReaction(chatId: String, messageId: String, myUid: String, emoji: String) = Result.success(Unit)
      override suspend fun deleteMessageForMe(chatId: String, messageId: String, myUid: String) = Result.success(Unit)
      override suspend fun deleteMessageForEveryone(chatId: String, messageId: String, myUid: String) = Result.success(Unit)
      override suspend fun clearChatMessages(chatId: String, myUid: String) = Result.success(Unit)
      override suspend fun blockUser(chatId: String, myUid: String, partnerUid: String, partnerUsername: String) = Result.success(Unit)
      override suspend fun unblockUser(chatId: String, myUid: String, partnerUid: String) = Result.success(Unit)
      override fun observeBlockedUsers(myUid: String) = kotlinx.coroutines.flow.flowOf(emptyList<com.example.data.model.BlockRecord>())
      override suspend fun unblockUserRecord(myUid: String, blockedUid: String) = Result.success(Unit)
      override suspend fun submitReport(myUid: String, reportedUid: String, chatId: String, reason: com.example.data.model.ReportReason, excerpt: String?) = Result.success(Unit)
    }

    val noopPresenceService = object : com.example.data.remote.PresenceService {
      override fun bindPresence(myUid: String, enabled: Boolean) = Unit
      override suspend fun goOfflineAndClear(myUid: String, removeNode: Boolean) = Unit
      override fun observeUserStatus(uid: String) = kotlinx.coroutines.flow.flowOf<com.example.data.model.PresenceStatus?>(null)
      override suspend fun setTyping(chatId: String, myUid: String, typing: Boolean) = Unit
      override fun observeTyping(chatId: String, partnerUid: String) = kotlinx.coroutines.flow.flowOf(false)
    }

    val throwingStoriesService = object : com.example.data.remote.StoriesService {
      override suspend fun fetchActiveStoriesForOwners(ownerUids: List<String>, myUid: String): Result<List<com.example.data.model.OwnerStoryGroup>> {
        throw IllegalStateException("Simulated story query crash")
      }
      override suspend fun createStoryFromFile(profile: com.example.data.model.UserProfile, storyId: String, file: File, fileName: String, mimeType: String) =
        Result.failure<com.example.data.model.StoryItem>(IllegalStateException("Unused"))
      override suspend fun toggleLike(storyId: String, myUid: String) = Result.success(emptyList<String>())
      override suspend fun deleteStory(story: com.example.data.model.StoryItem, myUid: String) = Result.success(Unit)
    }

    val vm = com.example.ui.chats.ChatListViewModel(
      chatService = throwingChatService,
      presenceService = noopPresenceService,
      preferences = com.example.data.local.MioPreferences(app),
      currentUserId = "uid_crash_test",
      storiesService = throwingStoriesService,
    )

    org.robolectric.shadows.ShadowLooper.idleMainLooper()
    assertTrue(vm.chatsState.value is com.example.data.model.UiState.Error)
    vm.refreshStories()
    org.robolectric.shadows.ShadowLooper.idleMainLooper()
  }

  @Test
  fun `room database migrates cleanly from v1 to v3 without losing messages`() = runBlocking {
    val app = ApplicationProvider.getApplicationContext<Context>()
    val dbFile = app.getDatabasePath("test_migration_v1_to_v3.db")
    dbFile.parentFile?.mkdirs()
    dbFile.delete()

    val openHelper = androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory().create(
      androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(app)
        .name(dbFile.absolutePath)
        .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(1) {
          override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
            db.execSQL(
              """
              CREATE TABLE IF NOT EXISTS `local_messages` (
                `id` TEXT NOT NULL,
                `chatId` TEXT NOT NULL,
                `ownerUid` TEXT NOT NULL,
                `senderUid` TEXT NOT NULL,
                `recipientUid` TEXT NOT NULL,
                `type` TEXT NOT NULL,
                `textBody` TEXT NOT NULL,
                `moodId` TEXT,
                `replyToMessageId` TEXT,
                `replyToSenderName` TEXT,
                `replyToSnippet` TEXT,
                `status` TEXT NOT NULL,
                `deletedForMe` INTEGER NOT NULL,
                `deletedForEveryone` INTEGER NOT NULL,
                `reactionsJson` TEXT NOT NULL,
                `timestampMs` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
              )
              """.trimIndent()
            )
            db.execSQL(
              "CREATE INDEX IF NOT EXISTS `index_local_messages_chatId_timestampMs` ON `local_messages` (`chatId`, `timestampMs`)"
            )
            db.execSQL(
              """
              INSERT INTO `local_messages` VALUES (
                'legacy_1', 'c1', 'u1', 'u1', 'u2', 'text', 'Hello from v1',
                NULL, NULL, NULL, NULL, 'sent', 0, 0, '{}', 1000
              )
              """.trimIndent()
            )
          }

          override fun onUpgrade(db: androidx.sqlite.db.SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        })
        .build()
    )
    openHelper.writableDatabase.close()

    val migratedDb = androidx.room.Room.databaseBuilder(
      app,
      com.example.data.local.MioDatabase::class.java,
      dbFile.absolutePath,
    )
      .addMigrations(
        com.example.data.local.MioDatabase.MIGRATION_1_2,
        com.example.data.local.MioDatabase.MIGRATION_2_3,
        com.example.data.local.MioDatabase.MIGRATION_3_4,
        com.example.data.local.MioDatabase.MIGRATION_4_5,
        com.example.data.local.MioDatabase.MIGRATION_5_6,
      )
      .allowMainThreadQueries()
      .build()

    try {
      val existing = migratedDb.localMessageDao().getById("legacy_1", "u1")
      assertEquals("Hello from v1", existing?.textBody)
      assertEquals(null, existing?.replyStoryId)
      assertEquals(null, existing?.replyStoryImageUrl)
      assertEquals(null, existing?.audioFilePath)
      assertEquals(0L, existing?.audioDurationMs)
      assertEquals(0L, existing?.editedAtMs)

      val callDao = migratedDb.localCallLogDao()
      callDao.upsert(
        com.example.data.local.LocalCallLogEntity(
          id = "call_1",
          ownerUid = "u1",
          chatId = "c1",
          peerUid = "u2",
          peerName = "Partner",
          peerUsername = "partner",
          isOutgoing = true,
          callType = "video",
          status = "connected",
          wasConnected = true,
          timestampMs = 2000L,
          durationSec = 42L,
        ),
      )
      callDao.updateOutcome("call_1", "u1", "ended", true, 55L)
      callDao.deleteByIds(listOf("call_1"), "u1")
    } finally {
      migratedDb.close()
      dbFile.delete()
    }
  }

  @Test
  fun `chatListViewModel preloads own story views resolves liker profiles and blocks self like`() {
    val app = ApplicationProvider.getApplicationContext<Context>()
    val myUid = "owner_uid_1"
    val partnerUid = "viewer_uid_2"
    val likerUid = "liker_uid_3"
    val nowMs = System.currentTimeMillis()
    val ownStory = com.example.data.model.StoryItem(
      id = "story_own_1",
      ownerUid = myUid,
      ownerUsername = "owner",
      ownerDisplayName = "Owner",
      imageUrl = "https://example.com/story.webp",
      cloudinaryPublicId = "story_own_1",
      likes = listOf(likerUid),
      createdAtMs = nowMs - 60_000L,
      expiresAtMs = nowMs + 3_600_000L,
    )
    val ownGroup = com.example.data.model.OwnerStoryGroup(
      ownerUid = myUid,
      ownerUsername = "owner",
      ownerDisplayName = "Owner",
      stories = listOf(ownStory),
    )

    val noopChatService = object : com.example.data.remote.ChatService {
      override fun observeChats(myUid: String) = kotlinx.coroutines.flow.flowOf(emptyList<com.example.data.model.ChatThreadPreview>())
      override suspend fun cleanupExpiredRelayDocs(myUid: String) = Unit
      override fun observeChat(chatId: String, myUid: String) = kotlinx.coroutines.flow.flowOf<com.example.data.model.ChatThreadPreview?>(null)
      override fun observeMessages(chatId: String, myUid: String, partnerDisplayName: String, partnerPublicKey: String) =
        kotlinx.coroutines.flow.flowOf(emptyList<com.example.data.model.ChatMessage>())
      override suspend fun findUserByExactUsername(rawUsername: String, myUid: String) =
        Result.success<com.example.data.model.UsernameClaim?>(null)
      override suspend fun sendChatRequest(myProfile: com.example.data.model.UserProfile, target: com.example.data.model.UsernameClaim) =
        Result.success("chat_1")
      override suspend fun respondToChatRequest(chatId: String, accept: Boolean) = Result.success(Unit)
      override suspend fun sendMessage(chat: com.example.data.model.ChatThreadPreview, myProfile: com.example.data.model.UserProfile, content: com.example.data.model.MessageContent, replyQuote: com.example.data.model.ReplyQuote?) =
        Result.success(Unit)
      override suspend fun retryFailedMessage(chat: com.example.data.model.ChatThreadPreview, myProfile: com.example.data.model.UserProfile, messageId: String) =
        Result.success(Unit)
      override suspend fun markChatAsRead(
        chatId: String,
        myUid: String,
        unreadMessageIds: List<String>,
        updateLastMessagePreviewStatus: Boolean,
        sendReadReceipt: Boolean,
      ) = Unit
      override suspend fun syncOutgoingReceiptStatus(
        chatId: String,
        myUid: String,
        lastMessageStatus: com.example.data.model.MessageStatus?,
        lastMessageTimeMs: Long,
        partnerLastReadAtMs: Long,
        partnerRepliedAtMs: Long,
        partnerLastDeliveredMessageId: String,
        partnerLastReadMessageId: String,
      ) = Unit
      override suspend fun setTyping(chatId: String, myUid: String, typing: Boolean) = Unit
      override suspend fun acknowledgeIncomingDelivery(chatId: String, myUid: String, partnerPublicKey: String) = Unit
      override suspend fun toggleReaction(chatId: String, messageId: String, myUid: String, emoji: String) = Result.success(Unit)
      override suspend fun deleteMessageForMe(chatId: String, messageId: String, myUid: String) = Result.success(Unit)
      override suspend fun deleteMessageForEveryone(chatId: String, messageId: String, myUid: String) = Result.success(Unit)
      override suspend fun clearChatMessages(chatId: String, myUid: String) = Result.success(Unit)
      override suspend fun blockUser(chatId: String, myUid: String, partnerUid: String, partnerUsername: String) = Result.success(Unit)
      override suspend fun unblockUser(chatId: String, myUid: String, partnerUid: String) = Result.success(Unit)
      override fun observeBlockedUsers(myUid: String) = kotlinx.coroutines.flow.flowOf(emptyList<com.example.data.model.BlockRecord>())
      override suspend fun unblockUserRecord(myUid: String, blockedUid: String) = Result.success(Unit)
      override suspend fun submitReport(myUid: String, reportedUid: String, chatId: String, reason: com.example.data.model.ReportReason, excerpt: String?) = Result.success(Unit)
    }

    val noopPresenceService = object : com.example.data.remote.PresenceService {
      override fun bindPresence(myUid: String, enabled: Boolean) = Unit
      override suspend fun goOfflineAndClear(myUid: String, removeNode: Boolean) = Unit
      override fun observeUserStatus(uid: String) = kotlinx.coroutines.flow.flowOf<com.example.data.model.PresenceStatus?>(null)
      override suspend fun setTyping(chatId: String, myUid: String, typing: Boolean) = Unit
      override fun observeTyping(chatId: String, partnerUid: String) = kotlinx.coroutines.flow.flowOf(false)
    }

    var toggleLikeCalled = false
    val fakeStoriesService = object : com.example.data.remote.StoriesService {
      override suspend fun fetchActiveStoriesForOwners(ownerUids: List<String>, myUid: String) =
        Result.success(listOf(ownGroup))
      override suspend fun createStoryFromFile(profile: com.example.data.model.UserProfile, storyId: String, file: File, fileName: String, mimeType: String) =
        Result.failure<com.example.data.model.StoryItem>(IllegalStateException("Unused"))
      override suspend fun toggleLike(storyId: String, myUid: String): Result<List<String>> {
        toggleLikeCalled = true
        return Result.success(listOf(myUid))
      }
      override suspend fun deleteStory(story: com.example.data.model.StoryItem, myUid: String) = Result.success(Unit)
      override fun observeStoryViews(storyId: String, ownerUid: String, myUid: String) = kotlinx.coroutines.flow.flowOf(
        listOf(
          com.example.data.model.StoryViewRecord(
            viewerUid = partnerUid,
            viewerUsername = "partner_two",
            viewerDisplayName = "Partner Two",
            viewerAvatarUrl = "https://example.com/p2.webp",
            viewedAtMs = nowMs - 10_000L,
          )
        )
      )
      override suspend fun fetchViewerProfiles(uids: List<String>) = mapOf(
        likerUid to com.example.data.model.UserProfile(
          uid = likerUid,
          username = "liker_three",
          displayName = "Liker Three",
          avatarUrl = "https://example.com/l3.webp",
        )
      )
    }

    val vm = com.example.ui.chats.ChatListViewModel(
      chatService = noopChatService,
      presenceService = noopPresenceService,
      preferences = com.example.data.local.MioPreferences(app),
      currentUserId = myUid,
      storiesService = fakeStoriesService,
    )

    vm.refreshStories()
    org.robolectric.shadows.ShadowLooper.idleMainLooper()
    assertEquals(1, vm.storyViewRecords.value[ownStory.id]?.size)
    assertEquals("partner_two", vm.storyViewRecords.value[ownStory.id]?.firstOrNull()?.viewerUsername)
    assertTrue(vm.storyViews.value[ownStory.id]?.contains(partnerUid) == true)
    assertEquals("Liker Three", vm.storyViewerProfiles.value[likerUid]?.displayName)

    vm.toggleStoryLike(ownStory)
    org.robolectric.shadows.ShadowLooper.idleMainLooper()
    assertFalse(toggleLikeCalled)
  }

  @Test
  fun `mainActivity launches and resumes without crashing`() {
    val app = ApplicationProvider.getApplicationContext<Context>()
    if (com.google.firebase.FirebaseApp.getApps(app).isEmpty()) {
      val options = com.google.firebase.FirebaseOptions.Builder()
        .setApplicationId("1:123456789012:android:abcdef123456")
        .setApiKey("AIzaSyTestKeyForRobolectric1234567890")
        .setProjectId("mio-test-project")
        .build()
      com.google.firebase.FirebaseApp.initializeApp(app, options)
    }
    val controller = org.robolectric.Robolectric.buildActivity(MainActivity::class.java).setup()
    org.robolectric.shadows.ShadowLooper.idleMainLooper()
    val activity = controller.get()
    assertFalse(activity.isFinishing)
    controller.pause().stop().destroy()
  }

  @Test
  fun `profileViewModel updates category and exposes required category options`() {
    val requiredCategories = listOf(
      "Artist",
      "Musician/band",
      "Blogger",
      "Clothing (Brand)",
      "Community",
      "Digital creator",
      "Education",
      "Entrepreneur",
      "Health/beauty",
      "Editor",
      "Writer",
      "Personal blog",
      "Product/service",
      "Gamer",
      "Restaurant",
      "Beauty, cosmetic & personal care",
      "Grocery Store",
      "Photographer",
      "Shopping & retail",
      "Reel creator",
      "Software Developer",
      "Video Game Programmer",
    )
    requiredCategories.forEach { category ->
      assertTrue(
        "Missing category: $category",
        com.example.core.config.MioConstants.PROFILE_CATEGORIES.contains(category),
      )
    }

    var savedCategory: String? = null
    val fakeAuthService = object : com.example.data.remote.AuthService {
      override fun observeUserProfile(uid: String) =
        kotlinx.coroutines.flow.flowOf(
          com.example.data.model.UserProfile(
            uid = uid,
            username = "mio_tester",
            displayName = "Mio Tester",
          )
        )

      override suspend fun claimUsernameAndCreateProfile(
        uid: String,
        rawUsername: String,
        displayName: String,
        ageConfirmed: Boolean,
      ) = Result.success(com.example.data.model.UserProfile())

      override suspend fun updateDisplayName(uid: String, username: String, displayName: String) =
        Result.success(Unit)

      override suspend fun updateProfile(uid: String, displayName: String, bio: String, photoUrl: String) =
        Result.success(Unit)

      override suspend fun updateCategory(uid: String, category: String): Result<Unit> {
        savedCategory = category
        return Result.success(Unit)
      }

      override suspend fun updatePrivacy(uid: String, isPrivate: Boolean) = Result.success(Unit)
      override suspend fun checkUsernameAvailable(rawUsername: String) = Result.success(true)
      override suspend fun changeUsername(uid: String, oldUsername: String, newUsername: String) = Result.success(Unit)
      override suspend fun syncPublicKeyIfNeeded(profile: com.example.data.model.UserProfile) = Unit
      override suspend fun deleteAccount(uid: String, username: String) = Result.success(Unit)
    }

    val vm = com.example.ui.auth.ProfileViewModel(fakeAuthService, "uid_cat_1")
    var callbackFired = false
    vm.updateCategory("Digital creator") {
      callbackFired = true
    }
    org.robolectric.shadows.ShadowLooper.idleMainLooper()
    assertEquals("Digital creator", savedCategory)
    assertTrue(callbackFired)
  }

  @Test
  fun `chatDetailScreen animates typing with hindi and emoji and morphs rapid multi-line sends`() {
    val myProfile = com.example.data.model.UserProfile(
      uid = "uid_me",
      username = "me",
      displayName = "Me",
      publicKey = "pub_me",
    )
    val thread = com.example.data.model.ChatThreadPreview(
      chatId = "uid_me_uid_partner",
      partnerUid = "uid_partner",
      partnerUsername = "partner",
      partnerDisplayName = "Partner",
      partnerPublicKey = "pub_partner",
      status = com.example.data.model.ChatRequestStatus.ACCEPTED,
      initiatorUid = "uid_me",
      blockedByMe = false,
      blockedByPartner = false,
      partnerTyping = false,
      unreadCount = 0,
      lastMessagePreview = "",
      lastMessageSenderUid = "",
      lastMessageStatus = null,
      lastMessageTimeMs = 0L,
      mipStatus = com.example.data.model.MipStatus.NONE,
      mipSenderUid = "",
      mipNoteDecrypted = "",
      mipUpdatedTimeMs = 0L,
    )
    val messages = mutableStateListOf<com.example.data.model.ChatMessage>()
    var msgSeq = 1

    composeRule.setContent {
      com.example.ui.theme.MioTheme {
        com.example.ui.chats.ChatDetailScreen(
          myProfile = myProfile,
          chatState = com.example.data.model.UiState.Success(thread),
          messagesState = com.example.data.model.UiState.Success(messages.toList()),
          replyQuote = null,
          selectedMood = null,
          bannerNotice = null,
          useWallpaperMode = false,
          onBack = {},
          onTextChanged = {},
          onSendMessage = { _, rawText ->
            val trimmed = rawText.trim()
            if (trimmed.isEmpty()) return@ChatDetailScreen false
            messages.add(
              com.example.data.model.ChatMessage(
                id = "msg_${msgSeq++}",
                chatId = thread.chatId,
                senderUid = myProfile.uid,
                recipientUid = thread.partnerUid,
                content = com.example.data.model.MessageContent.Text(trimmed),
                status = com.example.data.model.MessageStatus.SENT,
                timestampMs = 1_700_000_000_000L + msgSeq * 100L,
              )
            )
            true
          },
          onRetryFailedMessage = { _, _ -> },
          onSetReplyQuote = { _, _ -> },
          onClearReplyQuote = {},
          onSelectMood = {},
          onToggleReaction = { _, _ -> },
          onDeleteForMe = {},
          onDeleteForEveryone = {},
          onClearChat = {},
          onRespondToChatInvite = {},
          onBlockPartner = {},
          onUnblockPartner = {},
          onReportPartner = { _, _, _ -> },
          onSendMipLetter = { _, _, _ -> },
          onRespondToMip = { _, _ -> },
          onDismissBanner = {},
          onRetry = {},
        )
      }
    }

    val firstMsg = "नमस्ते ❤️\nLine two\nLine three"
    composeRule.onNodeWithTag("message_composer_input").performTextInput(firstMsg)
    composeRule.mainClock.advanceTimeBy(120L)
    composeRule.onNodeWithTag("send_message_button").performClick()

    // Immediately send a second message while first droplet is still mid-flight
    composeRule.mainClock.advanceTimeBy(100L)
    val secondMsg = "Second rapid drop 🚀"
    composeRule.onNodeWithTag("message_composer_input").performTextInput(secondMsg)
    composeRule.onNodeWithTag("send_message_button").performClick()

    // Advance past 600ms water-drop morph + list settle
    composeRule.mainClock.advanceTimeBy(800L)
    composeRule.waitForIdle()

    assertEquals(2, messages.size)
    composeRule.onNodeWithText(firstMsg).assertIsDisplayed()
    composeRule.onNodeWithText(secondMsg).assertIsDisplayed()
  }

  @Test
  fun send_bubble_travels_full_distance_to_top_target_and_hands_off_seamlessly() {
    val myProfile = com.example.data.model.UserProfile(
      uid = "uid_me",
      username = "me",
      displayName = "Me",
      publicKey = "pub_me",
    )
    val thread = com.example.data.model.ChatThreadPreview(
      chatId = "uid_me_uid_partner",
      partnerUid = "uid_partner",
      partnerUsername = "partner",
      partnerDisplayName = "Partner",
      partnerPublicKey = "pub_partner",
      status = com.example.data.model.ChatRequestStatus.ACCEPTED,
      initiatorUid = "uid_me",
      blockedByMe = false,
      blockedByPartner = false,
      partnerTyping = false,
      unreadCount = 0,
      lastMessagePreview = "",
      lastMessageSenderUid = "",
      lastMessageStatus = null,
      lastMessageTimeMs = 0L,
      mipStatus = com.example.data.model.MipStatus.NONE,
      mipSenderUid = "",
      mipNoteDecrypted = "",
      mipUpdatedTimeMs = 0L,
    )
    val messages = mutableStateListOf<com.example.data.model.ChatMessage>()

    composeRule.setContent {
      com.example.ui.theme.MioTheme {
        com.example.ui.chats.ChatDetailScreen(
          myProfile = myProfile,
          chatState = com.example.data.model.UiState.Success(thread),
          messagesState = com.example.data.model.UiState.Success(messages.toList()),
          replyQuote = null,
          selectedMood = null,
          bannerNotice = null,
          useWallpaperMode = false,
          onBack = {},
          onTextChanged = {},
          onSendMessage = { _, rawText ->
            val trimmed = rawText.trim()
            if (trimmed.isEmpty()) return@ChatDetailScreen false
            messages.add(
              com.example.data.model.ChatMessage(
                id = "msg_1",
                chatId = thread.chatId,
                senderUid = myProfile.uid,
                recipientUid = thread.partnerUid,
                content = com.example.data.model.MessageContent.Text(trimmed),
                status = com.example.data.model.MessageStatus.SENT,
                timestampMs = 1_700_000_000_000L,
              )
            )
            true
          },
          onRetryFailedMessage = { _, _ -> },
          onSetReplyQuote = { _, _ -> },
          onClearReplyQuote = {},
          onSelectMood = {},
          onToggleReaction = { _, _ -> },
          onDeleteForMe = {},
          onDeleteForEveryone = {},
          onClearChat = {},
          onRespondToChatInvite = {},
          onBlockPartner = {},
          onUnblockPartner = {},
          onReportPartner = { _, _, _ -> },
          onSendMipLetter = { _, _, _ -> },
          onRespondToMip = { _, _ -> },
          onDismissBanner = {},
          onRetry = {},
        )
      }
    }

    val body = "Flying all the way up"
    composeRule.onNodeWithTag("message_composer_input").performTextInput(body)
    composeRule.waitForIdle()
    val composerBounds = composeRule.onNodeWithTag("message_composer_input").getBoundsInRoot()

    composeRule.mainClock.autoAdvance = false
    composeRule.onNodeWithTag("send_message_button").performClick()

    // Let layout settle so the new target bubble is measured anchored just above the composer
    composeRule.mainClock.advanceTimeBy(32L)
    val targetBubbleBounds = composeRule.onNodeWithTag("message_bubble_msg_1").getBoundsInRoot()
    assertTrue(
      "Expected target bubble bottom (${targetBubbleBounds.bottom}) above or at composer top (${composerBounds.top})",
      targetBubbleBounds.bottom <= composerBounds.top,
    )

    // Mid-flight (~180ms of 350ms): flying overlay is active while travelling to the anchored target
    composeRule.mainClock.advanceTimeBy(180L)
    val midFlightBounds = composeRule.onNodeWithTag("flying_send_bubble_1").getBoundsInRoot()
    assertTrue(
      "Expected mid-flight bubble (${midFlightBounds.top}) above bottom of composer (${composerBounds.bottom})",
      midFlightBounds.top < composerBounds.bottom,
    )

    // Complete flight (past 350ms): flying overlay is removed and real bubble is displayed
    composeRule.mainClock.autoAdvance = true
    composeRule.mainClock.advanceTimeBy(250L)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("flying_send_bubble_1").assertDoesNotExist()
    composeRule.onNodeWithTag("message_bubble_msg_1").assertIsDisplayed()
    composeRule.onNodeWithText(body).assertIsDisplayed()
  }

  @Test
  fun `composer toggles mic and send, switches to voice mode, hides side buttons while holding, and sends m4a`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO)

    val myProfile = com.example.data.model.UserProfile(
      uid = "uid_me",
      username = "me",
      displayName = "Me",
      publicKey = "pub_me",
    )
    val thread = com.example.data.model.ChatThreadPreview(
      chatId = "uid_me_uid_partner",
      partnerUid = "uid_partner",
      partnerUsername = "partner",
      partnerDisplayName = "Partner",
      partnerPublicKey = "pub_partner",
      status = com.example.data.model.ChatRequestStatus.ACCEPTED,
      initiatorUid = "uid_me",
      blockedByMe = false,
      blockedByPartner = false,
      partnerTyping = false,
      unreadCount = 0,
      lastMessagePreview = "",
      lastMessageSenderUid = "",
      lastMessageStatus = null,
      lastMessageTimeMs = 0L,
      mipStatus = com.example.data.model.MipStatus.NONE,
      mipSenderUid = "",
      mipNoteDecrypted = "",
      mipUpdatedTimeMs = 0L,
    )
    val messages = mutableStateListOf<com.example.data.model.ChatMessage>()
    val sentAudioFiles = mutableListOf<File>()
    var recorderReleaseCount = 0
    var nextDurationMs = 1_400L

    val fakeRecorderFactory: (Context, () -> Unit) -> com.example.core.media.VoiceNoteRecorder = { ctx, _ ->
      object : com.example.core.media.VoiceNoteRecorder {
        private var currentFile: File? = null
        override fun start(): Result<Unit> {
          currentFile = File.createTempFile("mio_voice_", ".m4a", ctx.cacheDir).apply {
            writeBytes(byteArrayOf(0x00, 0x00, 0x00, 0x18, 0x66, 0x74, 0x79, 0x70))
          }
          return Result.success(Unit)
        }
        override fun stopAndFinish(minDurationMs: Long): Result<File?> {
          val f = currentFile
          currentFile = null
          return if (nextDurationMs >= minDurationMs && f != null && f.length() > 0L) {
            Result.success(f)
          } else {
            f?.delete()
            Result.success(null)
          }
        }
        override fun cancelAndRelease() {
          recorderReleaseCount++
          currentFile?.delete()
          currentFile = null
        }
        override fun currentElapsedMs(): Long = nextDurationMs
      }
    }

    composeRule.setContent {
      com.example.ui.theme.MioTheme {
        com.example.ui.chats.ChatDetailScreen(
          myProfile = myProfile,
          chatState = com.example.data.model.UiState.Success(thread),
          messagesState = com.example.data.model.UiState.Success(messages.toList()),
          replyQuote = null,
          selectedMood = null,
          bannerNotice = null,
          useWallpaperMode = false,
          onBack = {},
          onTextChanged = {},
          onSendMessage = { _, _ -> false },
          onRetryFailedMessage = { _, _ -> },
          onSetReplyQuote = { _, _ -> },
          onClearReplyQuote = {},
          onSelectMood = {},
          onToggleReaction = { _, _ -> },
          onDeleteForMe = {},
          onDeleteForEveryone = {},
          onClearChat = {},
          onRespondToChatInvite = {},
          onBlockPartner = {},
          onUnblockPartner = {},
          onReportPartner = { _, _, _ -> },
          onSendMipLetter = { _, _, _ -> },
          onRespondToMip = { _, _ -> },
          onDismissBanner = {},
          onRetry = {},
          onSendVoiceNote = { _, file ->
            sentAudioFiles.add(file)
            messages.add(
              com.example.data.model.ChatMessage(
                id = "voice_${sentAudioFiles.size}",
                chatId = thread.chatId,
                senderUid = myProfile.uid,
                recipientUid = thread.partnerUid,
                content = com.example.data.model.MessageContent.Voice(file.absolutePath, 1_400L),
                status = com.example.data.model.MessageStatus.SENT,
                timestampMs = 1_700_000_000_000L,
              )
            )
          },
          voiceRecorderFactory = fakeRecorderFactory,
        )
      }
    }

    // 1. Empty text -> Mic button shown, Send button absent
    composeRule.onNodeWithTag("composer_mic_button").assertIsDisplayed()
    composeRule.onNodeWithTag("send_message_button").assertDoesNotExist()

    // 2. Typing text -> Send button shown, Mic button absent
    composeRule.onNodeWithTag("message_composer_input").performTextInput("Hey")
    composeRule.onNodeWithTag("send_message_button").assertIsDisplayed()
    composeRule.onNodeWithTag("composer_mic_button").assertDoesNotExist()

    // 3. Clearing text -> Mic button returns
    composeRule.onNodeWithTag("message_composer_input").performTextClearance()
    composeRule.onNodeWithTag("composer_mic_button").assertIsDisplayed()

    // 4. Switch to Voice Mode -> +, center mic pill, and keyboard buttons displayed
    composeRule.onNodeWithTag("composer_mic_button").performClick()
    composeRule.onNodeWithTag("voice_mode_plus_button").assertIsDisplayed()
    composeRule.onNodeWithTag("voice_mode_mic_pill").assertIsDisplayed()
    composeRule.onNodeWithTag("voice_mode_keyboard_button").assertIsDisplayed()

    // 5. Single tap on mic pill -> locks into hands-free recording with cancel (✕), red square stop (■), and send (✓)
    composeRule.onNodeWithTag("voice_mode_mic_pill").performTouchInput {
      down(center)
      up()
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("voice_mode_plus_button").assertDoesNotExist()
    composeRule.onNodeWithTag("voice_mode_keyboard_button").assertDoesNotExist()
    composeRule.onNodeWithTag("voice_mode_cancel_button").assertIsDisplayed()
    composeRule.onNodeWithTag("voice_mode_stop_button").assertIsDisplayed()
    composeRule.onNodeWithTag("voice_mode_confirm_send_button").assertIsDisplayed()
    assertEquals(0, sentAudioFiles.size)

    // 6. Tap red square (■) stop button -> enters preview state with play/pause -> tap ✓ to send & return crisp mic
    composeRule.onNodeWithTag("voice_mode_stop_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("voice_mode_preview_play_button").assertIsDisplayed()
    composeRule.onNodeWithTag("voice_mode_confirm_send_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("voice_mode_plus_button").assertIsDisplayed()
    composeRule.onNodeWithTag("voice_mode_keyboard_button").assertIsDisplayed()
    assertEquals(1, sentAudioFiles.size)
    assertTrue(sentAudioFiles[0].name.endsWith(".m4a"))
    assertEquals(app.cacheDir.absolutePath, sentAudioFiles[0].parentFile?.absolutePath)
    composeRule.onNodeWithTag("voice_play_button_voice_1").assertIsDisplayed()
    val returnedNodeAfterSend = composeRule.onNodeWithTag("voice_mode_mic_pill").fetchSemanticsNode()
    assertEquals(0f, returnedNodeAfterSend.config[com.example.ui.chats.VoiceBlurRadiusSemanticsKey], 0.01f)
    assertEquals(1f, returnedNodeAfterSend.config[com.example.ui.chats.VoiceIconAlphaSemanticsKey], 0.01f)

    // 7. Hold + swipe UP 2 cm -> immediately sends without duplicate send on release & returns crisp mic
    val twoCmPx = with(composeRule.density) { 2.cm.toPx() }
    composeRule.onNodeWithTag("voice_mode_mic_pill").performTouchInput {
      down(center)
      advanceEventTime(320L)
      moveBy(androidx.compose.ui.geometry.Offset(0f, -(twoCmPx + 8f)))
      up()
    }
    composeRule.waitForIdle()
    assertEquals(2, sentAudioFiles.size)
    composeRule.onNodeWithTag("voice_mode_plus_button").assertIsDisplayed()
    composeRule.onNodeWithTag("voice_mode_keyboard_button").assertIsDisplayed()

    // 8. Hold + swipe DOWN -> immediately cancels & discards file, returns crisp mic
    composeRule.onNodeWithTag("voice_mode_mic_pill").performTouchInput {
      down(center)
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("voice_mode_plus_button").assertDoesNotExist()
    composeRule.onNodeWithTag("voice_mode_mic_pill").performTouchInput {
      advanceEventTime(320L)
      moveBy(androidx.compose.ui.geometry.Offset(0f, 220f))
      up()
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("voice_mode_plus_button").assertIsDisplayed()
    composeRule.onNodeWithTag("voice_mode_keyboard_button").assertIsDisplayed()
    assertEquals(2, sentAudioFiles.size)
    assertTrue(recorderReleaseCount >= 1)
    val returnedNodeAfterCancel = composeRule.onNodeWithTag("voice_mode_mic_pill").fetchSemanticsNode()
    assertEquals(0f, returnedNodeAfterCancel.config[com.example.ui.chats.VoiceBlurRadiusSemanticsKey], 0.01f)
    assertEquals(1f, returnedNodeAfterCancel.config[com.example.ui.chats.VoiceIconAlphaSemanticsKey], 0.01f)

    // 9. Too-short hold-and-release recording discards file and keeps side buttons visible
    nextDurationMs = 100L
    composeRule.onNodeWithTag("voice_mode_mic_pill").performTouchInput {
      down(center)
      advanceEventTime(320L)
      up()
    }
    composeRule.waitForIdle()
    assertEquals(2, sentAudioFiles.size)

    // 10. Single tap -> cancel (✕) discards recording and returns crisp mic with zero blur
    nextDurationMs = 1_500L
    composeRule.onNodeWithTag("voice_mode_mic_pill").performTouchInput {
      down(center)
      up()
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("voice_mode_stop_button").assertIsDisplayed()
    composeRule.onNodeWithTag("voice_mode_cancel_button").performClick()
    composeRule.waitForIdle()
    assertEquals(2, sentAudioFiles.size)
    composeRule.onNodeWithTag("voice_mode_plus_button").assertIsDisplayed()
    val returnedNodeAfterTapCancel = composeRule.onNodeWithTag("voice_mode_mic_pill").fetchSemanticsNode()
    assertEquals(0f, returnedNodeAfterTapCancel.config[com.example.ui.chats.VoiceBlurRadiusSemanticsKey], 0.01f)
    assertEquals(1f, returnedNodeAfterTapCancel.config[com.example.ui.chats.VoiceIconAlphaSemanticsKey], 0.01f)

    // 11. Keyboard button returns to typing composer
    composeRule.onNodeWithTag("voice_mode_keyboard_button").performClick()
    composeRule.onNodeWithTag("message_composer_input").assertIsDisplayed()
    composeRule.onNodeWithTag("composer_mic_button").assertIsDisplayed()

    sentAudioFiles.forEach { it.delete() }
  }

  @Test
  fun `androidVoiceNoteRecorder cleans up temp m4a files on cancel or empty stop`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val recorder = com.example.core.media.AndroidVoiceNoteRecorder(app)
    val cacheBefore = app.cacheDir.listFiles()?.map { it.name }?.toSet().orEmpty()

    recorder.start()
    recorder.cancelAndRelease()
    val cacheAfterCancel = app.cacheDir.listFiles()?.map { it.name }?.toSet().orEmpty()
    assertEquals(cacheBefore, cacheAfterCancel)
  }

  @Test
  fun `voice wave overlay syncs listening and sending status pills without duplicate recorder or mic pill`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO)

    val myProfile = com.example.data.model.UserProfile(
      uid = "uid_me",
      username = "me",
      displayName = "Me",
      publicKey = "pub_me",
    )
    val thread = com.example.data.model.ChatThreadPreview(
      chatId = "uid_me_uid_partner",
      partnerUid = "uid_partner",
      partnerUsername = "partner",
      partnerDisplayName = "Partner",
      partnerPublicKey = "pub_partner",
      status = com.example.data.model.ChatRequestStatus.ACCEPTED,
      initiatorUid = "uid_me",
      blockedByMe = false,
      blockedByPartner = false,
      partnerTyping = false,
      unreadCount = 0,
      lastMessagePreview = "",
      lastMessageSenderUid = "",
      lastMessageStatus = null,
      lastMessageTimeMs = 0L,
      mipStatus = com.example.data.model.MipStatus.NONE,
      mipSenderUid = "",
      mipNoteDecrypted = "",
      mipUpdatedTimeMs = 0L,
    )
    val sentAudioFiles = mutableListOf<File>()
    var factoryInvocations = 0
    var recorderStarts = 0

    val fakeRecorderFactory: (Context, () -> Unit) -> com.example.core.media.VoiceNoteRecorder = { ctx, _ ->
      factoryInvocations++
      object : com.example.core.media.VoiceNoteRecorder {
        private var currentFile: File? = null
        override fun start(): Result<Unit> {
          recorderStarts++
          currentFile = File.createTempFile("mio_voice_", ".m4a", ctx.cacheDir).apply {
            writeBytes(byteArrayOf(0x00, 0x00, 0x00, 0x18, 0x66, 0x74, 0x79, 0x70))
          }
          return Result.success(Unit)
        }
        override fun stopAndFinish(minDurationMs: Long): Result<File?> {
          val f = currentFile
          currentFile = null
          return Result.success(f)
        }
        override fun cancelAndRelease() {
          currentFile?.delete()
          currentFile = null
        }
        override fun currentElapsedMs(): Long = 1_200L
      }
    }

    composeRule.setContent {
      com.example.ui.theme.MioTheme {
        com.example.ui.chats.ChatDetailScreen(
          myProfile = myProfile,
          chatState = com.example.data.model.UiState.Success(thread),
          messagesState = com.example.data.model.UiState.Success(emptyList()),
          replyQuote = null,
          selectedMood = null,
          bannerNotice = null,
          useWallpaperMode = false,
          onBack = {},
          onTextChanged = {},
          onSendMessage = { _, _ -> false },
          onRetryFailedMessage = { _, _ -> },
          onSetReplyQuote = { _, _ -> },
          onClearReplyQuote = {},
          onSelectMood = {},
          onToggleReaction = { _, _ -> },
          onDeleteForMe = {},
          onDeleteForEveryone = {},
          onClearChat = {},
          onRespondToChatInvite = {},
          onBlockPartner = {},
          onUnblockPartner = {},
          onReportPartner = { _, _, _ -> },
          onSendMipLetter = { _, _, _ -> },
          onRespondToMip = { _, _ -> },
          onDismissBanner = {},
          onRetry = {},
          onSendVoiceNote = { _, file -> sentAudioFiles.add(file) },
          voiceRecorderFactory = fakeRecorderFactory,
        )
      }
    }

    composeRule.onNodeWithTag("composer_mic_button").performClick()
    composeRule.waitForIdle()
    assertEquals(1, factoryInvocations)
    // Duplicate floating MioMicHoldPill must not be rendered
    composeRule.onNodeWithText("Listening").assertDoesNotExist()
    composeRule.onNodeWithText("Sending").assertDoesNotExist()
    val idleMicBounds = composeRule.onNodeWithTag("voice_mode_mic_pill").getBoundsInRoot()
    val idleMicCenterX = (idleMicBounds.left.value + idleMicBounds.right.value) / 2f

    // Hold mic pill -> wave enters RECORDING and shows Listening pill above centered mic pill
    composeRule.onNodeWithTag("voice_mode_mic_pill").performTouchInput {
      down(center)
    }
    composeRule.waitForIdle()
    assertEquals(1, recorderStarts)
    composeRule.onNodeWithText("Listening").assertIsDisplayed()
    val holdingMicBounds = composeRule.onNodeWithTag("voice_mode_mic_pill").getBoundsInRoot()
    val holdingMicCenterX = (holdingMicBounds.left.value + holdingMicBounds.right.value) / 2f
    assertTrue(
      "Expected mic pill center X to stay centered on hold ($idleMicCenterX vs $holdingMicCenterX)",
      kotlin.math.abs(holdingMicCenterX - idleMicCenterX) < 2f,
    )
    val listeningBounds = composeRule.onNodeWithText("Listening").getBoundsInRoot()
    assertTrue(
      "Expected Listening pill (${listeningBounds.bottom}) above mic pill (${holdingMicBounds.top})",
      listeningBounds.bottom < holdingMicBounds.top,
    )

    // Hold + release (> tap timeout) -> wave enters SENDING_DISSOLVE and shows Sending pill, then settles to IDLE
    composeRule.mainClock.autoAdvance = false
    composeRule.onNodeWithTag("voice_mode_mic_pill").performTouchInput {
      advanceEventTime(320L)
      up()
    }
    composeRule.waitForIdle()
    composeRule.mainClock.advanceTimeBy(160L)
    composeRule.waitForIdle()
    assertEquals(1, sentAudioFiles.size)
    composeRule.onNodeWithText("Sending").assertIsDisplayed()

    composeRule.mainClock.autoAdvance = true
    composeRule.mainClock.advanceTimeBy(2_500L)
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Sending").assertDoesNotExist()
    composeRule.onNodeWithText("Listening").assertDoesNotExist()

    // Hold then drag UP 2 cm -> immediately sends & enters Sending without duplicate send on release
    val twoCmPx = with(composeRule.density) { 2.cm.toPx() }
    composeRule.onNodeWithTag("voice_mode_mic_pill").performTouchInput {
      down(center)
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Listening").assertIsDisplayed()

    composeRule.mainClock.autoAdvance = false
    composeRule.onNodeWithTag("voice_mode_mic_pill").performTouchInput {
      advanceEventTime(320L)
      moveBy(androidx.compose.ui.geometry.Offset(0f, -(twoCmPx + 8f)))
      up()
    }
    composeRule.waitForIdle()
    composeRule.mainClock.advanceTimeBy(160L)
    composeRule.waitForIdle()
    assertEquals(2, sentAudioFiles.size)
    composeRule.onNodeWithText("Sending").assertIsDisplayed()

    composeRule.mainClock.autoAdvance = true
    composeRule.mainClock.advanceTimeBy(2_500L)
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Sending").assertDoesNotExist()

    // Hold then drag DOWN -> immediately cancels & retreats without Sending pill
    composeRule.onNodeWithTag("voice_mode_mic_pill").performTouchInput {
      down(center)
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Listening").assertIsDisplayed()

    composeRule.onNodeWithTag("voice_mode_mic_pill").performTouchInput {
      advanceEventTime(320L)
      moveBy(androidx.compose.ui.geometry.Offset(0f, 220f))
      up()
    }
    composeRule.waitForIdle()
    assertEquals(2, sentAudioFiles.size)
    composeRule.onNodeWithText("Listening").assertDoesNotExist()
    composeRule.onNodeWithText("Sending").assertDoesNotExist()

    sentAudioFiles.forEach { it.delete() }
  }

  @Test
  fun `voice wave uses gel lens config parameters, 82dp to 98dp x 46dp pill, and never renders Thinking`() {
    assertEquals(1.05f, com.mio.app.ui.voice.MioWaveConfig.START_CENTER_Y_PCT)
    assertEquals(0.68f, com.mio.app.ui.voice.MioWaveConfig.STOP_CENTER_Y_PCT)
    assertEquals(0.65f, com.mio.app.ui.voice.MioWaveConfig.RISE_DURATION_SEC)
    assertEquals(4.0f, com.mio.app.ui.voice.MioWaveConfig.BREATH_AMPLITUDE_DP)
    assertEquals(56.0f, com.mio.app.ui.voice.MioWaveConfig.ORB_RADIUS_DP)
    assertEquals(120.0f, com.mio.app.ui.voice.MioWaveConfig.SEND_GLIDE_DP)
    assertEquals(850f, com.mio.app.ui.voice.MioWaveConfig.SEND_DISSOLVE_DURATION_MS)
    assertEquals(380f, com.mio.app.ui.voice.MioWaveConfig.CANCEL_RETREAT_DURATION_MS)

    val app = ApplicationProvider.getApplicationContext<Application>()
    org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO)

    val myProfile = com.example.data.model.UserProfile(
      uid = "uid_me",
      username = "me",
      displayName = "Me",
      publicKey = "pub_me",
    )
    val thread = com.example.data.model.ChatThreadPreview(
      chatId = "uid_me_uid_partner",
      partnerUid = "uid_partner",
      partnerUsername = "partner",
      partnerDisplayName = "Partner",
      partnerPublicKey = "pub_partner",
      status = com.example.data.model.ChatRequestStatus.ACCEPTED,
      initiatorUid = "uid_me",
      blockedByMe = false,
      blockedByPartner = false,
      partnerTyping = false,
      unreadCount = 0,
      lastMessagePreview = "",
      lastMessageSenderUid = "",
      lastMessageStatus = null,
      lastMessageTimeMs = 0L,
      mipStatus = com.example.data.model.MipStatus.NONE,
      mipSenderUid = "",
      mipNoteDecrypted = "",
      mipUpdatedTimeMs = 0L,
    )
    val sentAudioFiles = mutableListOf<File>()
    val fakeRecorderFactory: (Context, () -> Unit) -> com.example.core.media.VoiceNoteRecorder = { ctx, _ ->
      object : com.example.core.media.VoiceNoteRecorder {
        private var currentFile: File? = null
        override fun start(): Result<Unit> {
          currentFile = File.createTempFile("mio_voice_", ".m4a", ctx.cacheDir).apply {
            writeBytes(byteArrayOf(0x00, 0x00, 0x00, 0x18, 0x66, 0x74, 0x79, 0x70))
          }
          return Result.success(Unit)
        }
        override fun stopAndFinish(minDurationMs: Long): Result<File?> {
          val f = currentFile
          currentFile = null
          return Result.success(f)
        }
        override fun cancelAndRelease() {
          currentFile?.delete()
          currentFile = null
        }
        override fun currentElapsedMs(): Long = 8_000L
        override fun currentAmplitude(): Float = 0f
      }
    }

    composeRule.setContent {
      com.example.ui.theme.MioTheme {
        com.example.ui.chats.ChatDetailScreen(
          myProfile = myProfile,
          chatState = com.example.data.model.UiState.Success(thread),
          messagesState = com.example.data.model.UiState.Success(emptyList()),
          replyQuote = null,
          selectedMood = null,
          bannerNotice = null,
          useWallpaperMode = false,
          onBack = {},
          onTextChanged = {},
          onSendMessage = { _, _ -> false },
          onRetryFailedMessage = { _, _ -> },
          onSetReplyQuote = { _, _ -> },
          onClearReplyQuote = {},
          onSelectMood = {},
          onToggleReaction = { _, _ -> },
          onDeleteForMe = {},
          onDeleteForEveryone = {},
          onClearChat = {},
          onRespondToChatInvite = {},
          onBlockPartner = {},
          onUnblockPartner = {},
          onReportPartner = { _, _, _ -> },
          onSendMipLetter = { _, _, _ -> },
          onRespondToMip = { _, _ -> },
          onDismissBanner = {},
          onRetry = {},
          onSendVoiceNote = { _, file -> sentAudioFiles.add(file) },
          voiceRecorderFactory = fakeRecorderFactory,
        )
      }
    }

    composeRule.onNodeWithTag("composer_mic_button").performClick()
    composeRule.waitForIdle()

    val idleBounds = composeRule.onNodeWithTag("voice_mode_mic_pill").getBoundsInRoot()
    assertEquals(82f, idleBounds.right.value - idleBounds.left.value, 1.5f)
    assertEquals(46f, idleBounds.bottom.value - idleBounds.top.value, 1.5f)

    composeRule.onNodeWithTag("voice_mode_mic_pill").performTouchInput { down(center) }
    composeRule.waitForIdle()
    composeRule.mainClock.advanceTimeBy(300L)
    composeRule.waitForIdle()

    val holdingBounds = composeRule.onNodeWithTag("voice_mode_mic_pill").getBoundsInRoot()
    assertEquals(176f, holdingBounds.right.value - holdingBounds.left.value, 1.5f)
    assertEquals(48f, holdingBounds.bottom.value - holdingBounds.top.value, 1.5f)
    composeRule.onNodeWithText("Listening").assertIsDisplayed()
    composeRule.onNodeWithText("Thinking", substring = true).assertDoesNotExist()

    composeRule.mainClock.autoAdvance = false
    composeRule.onNodeWithTag("voice_mode_mic_pill").performTouchInput {
      advanceEventTime(320L)
      up()
    }
    composeRule.waitForIdle()
    composeRule.mainClock.advanceTimeBy(160L)
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Sending").assertIsDisplayed()
    composeRule.onNodeWithText("Thinking", substring = true).assertDoesNotExist()

    composeRule.mainClock.autoAdvance = true
    composeRule.mainClock.advanceTimeBy(2_500L)
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Sending").assertDoesNotExist()
    composeRule.onNodeWithText("Thinking", substring = true).assertDoesNotExist()

    val returnedIdleBounds = composeRule.onNodeWithTag("voice_mode_mic_pill").getBoundsInRoot()
    assertEquals(82f, returnedIdleBounds.right.value - returnedIdleBounds.left.value, 1.5f)
    assertEquals(46f, returnedIdleBounds.bottom.value - returnedIdleBounds.top.value, 1.5f)

    // Verify 2.cm.toPx() scales proportionally across screen densities
    val mdpiPx = with(androidx.compose.ui.unit.Density(1f)) { 2.cm.toPx() }
    val xhdpiPx = with(androidx.compose.ui.unit.Density(2f)) { 2.cm.toPx() }
    val xxhdpiPx = with(androidx.compose.ui.unit.Density(3f)) { 2.cm.toPx() }
    assertEquals(125.984f, mdpiPx, 0.2f)
    assertEquals(mdpiPx * 2f, xhdpiPx, 0.2f)
    assertEquals(mdpiPx * 3f, xxhdpiPx, 0.2f)

    sentAudioFiles.forEach { it.delete() }
  }

  @Test
  fun `chat header displays Active, Active on time, or nothing when privacy is off, and uses Mio receipt signs`() {
    val myProfile = com.example.data.model.UserProfile(
      uid = "uid_me",
      username = "me",
      displayName = "Me",
      publicKey = "pub_me",
    )
    val baseThread = com.example.data.model.ChatThreadPreview(
      chatId = "uid_me_uid_partner",
      partnerUid = "uid_partner",
      partnerUsername = "partner",
      partnerDisplayName = "Partner",
      partnerPublicKey = "pub_partner",
      status = com.example.data.model.ChatRequestStatus.ACCEPTED,
      initiatorUid = "uid_me",
      blockedByMe = false,
      blockedByPartner = false,
      partnerTyping = false,
      partnerOnline = true,
      partnerLastActiveMs = 0L,
      unreadCount = 0,
      lastMessagePreview = "Night!",
      lastMessageSenderUid = "uid_me",
      lastMessageStatus = com.example.data.model.MessageStatus.READ,
      lastMessageTimeMs = 1_000L,
      mipStatus = com.example.data.model.MipStatus.NONE,
      mipSenderUid = "",
      mipNoteDecrypted = "",
      mipUpdatedTimeMs = 0L,
    )
    val threadState = androidx.compose.runtime.mutableStateOf(baseThread)
    val receiptsEnabledState = androidx.compose.runtime.mutableStateOf(true)
    val outgoingMessages = listOf(
      com.example.data.model.ChatMessage(
        id = "m_1",
        chatId = baseThread.chatId,
        senderUid = "uid_me",
        recipientUid = "uid_partner",
        content = com.example.data.model.MessageContent.Text("First"),
        status = com.example.data.model.MessageStatus.SENT,
        timestampMs = 1_000L,
      ),
      com.example.data.model.ChatMessage(
        id = "m_2",
        chatId = baseThread.chatId,
        senderUid = "uid_me",
        recipientUid = "uid_partner",
        content = com.example.data.model.MessageContent.Text("Second"),
        status = com.example.data.model.MessageStatus.READ,
        timestampMs = 2_000L,
      ),
    )

    composeRule.setContent {
      com.example.ui.theme.MioTheme {
        com.example.ui.chats.ChatDetailScreen(
          myProfile = myProfile,
          chatState = com.example.data.model.UiState.Success(threadState.value),
          messagesState = com.example.data.model.UiState.Success(outgoingMessages),
          replyQuote = null,
          selectedMood = null,
          bannerNotice = null,
          readReceiptsEnabled = receiptsEnabledState.value,
          onBack = {},
          onTextChanged = {},
          onSendMessage = { _, _ -> false },
          onRetryFailedMessage = { _, _ -> },
          onSetReplyQuote = { _, _ -> },
          onClearReplyQuote = {},
          onSelectMood = {},
          onToggleReaction = { _, _ -> },
          onDeleteForMe = {},
          onDeleteForEveryone = {},
          onClearChat = {},
          onRespondToChatInvite = {},
          onBlockPartner = {},
          onUnblockPartner = {},
          onReportPartner = { _, _, _ -> },
          onSendMipLetter = { _, _, _ -> },
          onRespondToMip = { _, _ -> },
          onDismissBanner = {},
          onRetry = {},
        )
      }
    }

    // 1. Online renders exact "Active" and receipt status ONLY under the latest sent message (m_2)
    composeRule.onNodeWithText("Active").assertIsDisplayed()
    composeRule.onNodeWithTag("message_status_m_1").assertDoesNotExist()
    composeRule.onNodeWithText("Sent").assertDoesNotExist()
    composeRule.onNodeWithTag("message_status_m_2").assertIsDisplayed()
    composeRule.onNodeWithText("Read").assertIsDisplayed()

    // 2. Offline with lastActive renders "Active on ..."
    threadState.value = baseThread.copy(
      partnerOnline = false,
      partnerLastActiveMs = System.currentTimeMillis() - 60_000L,
    )
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Active on ", substring = true).assertIsDisplayed()

    // 3. Privacy off / no status renders @partner handle below name and masks Read -> Delivered
    threadState.value = baseThread.copy(partnerOnline = false, partnerLastActiveMs = 0L)
    receiptsEnabledState.value = false
    composeRule.waitForIdle()
    val node = composeRule.onNodeWithTag("chat_header_status", useUnmergedTree = true)
    node.assertExists()
    composeRule.onNodeWithText("@partner", substring = true).assertExists()
    composeRule.onNodeWithText("Read").assertDoesNotExist()
    composeRule.onNodeWithTag("message_status_m_2").assertTextEquals("Delivered")
  }

  @Test
  fun `chat top app bar renders contact display name and handle cleanly with action buttons`() {
    val myProfile = com.example.data.model.UserProfile(
      uid = "uid_me",
      username = "me",
      displayName = "Me",
      publicKey = "pub_me",
    )
    val thread = com.example.data.model.ChatThreadPreview(
      chatId = "uid_me_uid_piyush",
      partnerUid = "uid_piyush",
      partnerUsername = "piyush",
      partnerDisplayName = "piyush",
      partnerPublicKey = "pub_piyush",
      status = com.example.data.model.ChatRequestStatus.ACCEPTED,
      initiatorUid = "uid_me",
      blockedByMe = false,
      blockedByPartner = false,
      partnerTyping = false,
      partnerOnline = false,
      partnerLastActiveMs = 0L,
      unreadCount = 0,
      lastMessagePreview = "Hello",
      lastMessageSenderUid = "uid_me",
      lastMessageStatus = com.example.data.model.MessageStatus.DELIVERED,
      lastMessageTimeMs = 1_000L,
      mipStatus = com.example.data.model.MipStatus.NONE,
      mipSenderUid = "",
      mipNoteDecrypted = "",
      mipUpdatedTimeMs = 0L,
    )

    composeRule.setContent {
      com.example.ui.theme.MioTheme {
        com.example.ui.chats.ChatDetailScreen(
          myProfile = myProfile,
          chatState = com.example.data.model.UiState.Success(thread),
          messagesState = com.example.data.model.UiState.Success(emptyList()),
          replyQuote = null,
          selectedMood = null,
          bannerNotice = null,
          onBack = {},
          onTextChanged = {},
          onSendMessage = { _, _ -> false },
          onRetryFailedMessage = { _, _ -> },
          onSetReplyQuote = { _, _ -> },
          onClearReplyQuote = {},
          onSelectMood = {},
          onToggleReaction = { _, _ -> },
          onDeleteForMe = {},
          onDeleteForEveryone = {},
          onClearChat = {},
          onRespondToChatInvite = {},
          onBlockPartner = {},
          onUnblockPartner = {},
          onReportPartner = { _, _, _ -> },
          onSendMipLetter = { _, _, _ -> },
          onRespondToMip = { _, _ -> },
          onDismissBanner = {},
          onRetry = {},
        )
      }
    }

    composeRule.onNodeWithText("piyush").assertIsDisplayed()
    composeRule.onNodeWithText("@piyush").assertExists()
    composeRule.onNodeWithTag("chat_back_button").assertIsDisplayed()
    composeRule.onNodeWithTag("chat_header_avatar").assertIsDisplayed()
    composeRule.onNodeWithTag("chat_header_profile_target").assertIsDisplayed()
    composeRule.onNodeWithTag("chat_voice_call_button").assertIsDisplayed()
    composeRule.onNodeWithTag("chat_overflow_button").assertIsDisplayed()
  }

  @Test
  fun `chat list row displays Mio status sign for outgoing preview`() {
    val myProfile = com.example.data.model.UserProfile(
      uid = "uid_me",
      username = "me",
      displayName = "Me",
      publicKey = "pub_me",
    )
    val thread = com.example.data.model.ChatThreadPreview(
      chatId = "chat_list_1",
      partnerUid = "uid_partner",
      partnerUsername = "partner",
      partnerDisplayName = "Partner",
      partnerPublicKey = "pub_partner",
      status = com.example.data.model.ChatRequestStatus.ACCEPTED,
      initiatorUid = "uid_me",
      blockedByMe = false,
      blockedByPartner = false,
      partnerTyping = false,
      unreadCount = 0,
      lastMessagePreview = "Sweet dreams",
      lastMessageSenderUid = "uid_me",
      lastMessageStatus = com.example.data.model.MessageStatus.DELIVERED,
      lastMessageTimeMs = System.currentTimeMillis(),
      mipStatus = com.example.data.model.MipStatus.NONE,
      mipSenderUid = "",
      mipNoteDecrypted = "",
      mipUpdatedTimeMs = 0L,
    )

    composeRule.setContent {
      com.example.ui.theme.MioTheme {
        com.example.ui.chats.ChatListScreen(
          myProfile = myProfile,
          chatsState = com.example.data.model.UiState.Success(listOf(thread)),
          searchResult = null,
          searchError = null,
          isSearching = false,
          actionMessage = null,
          chatWallpaperPath = null,
          contentPadding = androidx.compose.foundation.layout.PaddingValues(),
          onOpenChat = { _, _ -> },
          onDeleteChatHistory = {},
          onSearchExactUsername = {},
          onClearSearch = {},
          onSendChatRequest = {},
          onRespondToRequest = { _, _ -> },
          onRetry = {},
          onDismissActionMessage = {},
        )
      }
    }

    composeRule.onNodeWithTag("chat_list_lazy_column")
      .performScrollToNode(hasTestTag("chat_row_chat_list_1"))
    composeRule.onNodeWithTag("chat_list_status_chat_list_1", useUnmergedTree = true).assertIsDisplayed()
    composeRule.onNodeWithText("Delivered", useUnmergedTree = true).assertIsDisplayed()
    composeRule.onNodeWithText("You: Sweet dreams", useUnmergedTree = true).assertIsDisplayed()
  }

  @Test
  fun `chat list row displays Active online and last active status on chats thread screen`() {
    val now = System.currentTimeMillis()
    val myProfile = com.example.data.model.UserProfile(
      uid = "uid_me",
      username = "me",
      displayName = "Me",
      publicKey = "pub_me",
    )
    val baseThread = com.example.data.model.ChatThreadPreview(
      chatId = "chat_list_p1",
      partnerUid = "uid_partner",
      partnerUsername = "partner",
      partnerDisplayName = "Partner",
      partnerPublicKey = "pub_partner",
      status = com.example.data.model.ChatRequestStatus.ACCEPTED,
      initiatorUid = "uid_me",
      blockedByMe = false,
      blockedByPartner = false,
      partnerTyping = false,
      partnerOnline = true,
      partnerLastActiveMs = now,
      unreadCount = 0,
      lastMessagePreview = "Hey there",
      lastMessageSenderUid = "uid_partner",
      lastMessageStatus = com.example.data.model.MessageStatus.DELIVERED,
      lastMessageTimeMs = now,
      mipStatus = com.example.data.model.MipStatus.NONE,
      mipSenderUid = "",
      mipNoteDecrypted = "",
      mipUpdatedTimeMs = 0L,
    )
    val threadState = androidx.compose.runtime.mutableStateOf(baseThread)

    composeRule.setContent {
      com.example.ui.theme.MioTheme {
        com.example.ui.chats.ChatListScreen(
          myProfile = myProfile,
          chatsState = com.example.data.model.UiState.Success(listOf(threadState.value)),
          searchResult = null,
          searchError = null,
          isSearching = false,
          actionMessage = null,
          chatWallpaperPath = null,
          contentPadding = androidx.compose.foundation.layout.PaddingValues(),
          onOpenChat = { _, _ -> },
          onDeleteChatHistory = {},
          onSearchExactUsername = {},
          onClearSearch = {},
          onSendChatRequest = {},
          onRespondToRequest = { _, _ -> },
          onRetry = {},
          onDismissActionMessage = {},
        )
      }
    }

    composeRule.onNodeWithTag("chat_list_lazy_column")
      .performScrollToNode(hasTestTag("chat_row_chat_list_p1"))
    composeRule.onNodeWithTag("online_dot_chat_list_p1", useUnmergedTree = true).assertIsDisplayed()
    composeRule.onNodeWithTag("chat_list_presence_chat_list_p1", useUnmergedTree = true).assertIsDisplayed()
    composeRule.onNodeWithText("Active", useUnmergedTree = true).assertIsDisplayed()

    // Transition to offline with lastActive timestamp
    threadState.value = baseThread.copy(
      partnerOnline = false,
      partnerLastActiveMs = now - 60_000L,
    )
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("online_dot_chat_list_p1", useUnmergedTree = true).assertDoesNotExist()
    composeRule.onNodeWithTag("chat_list_presence_chat_list_p1", useUnmergedTree = true).assertIsDisplayed()
    composeRule.onNodeWithText("Active on ", substring = true, useUnmergedTree = true).assertIsDisplayed()

    // Blocking hides presence entirely
    threadState.value = baseThread.copy(blockedByMe = true)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("online_dot_chat_list_p1", useUnmergedTree = true).assertDoesNotExist()
    composeRule.onNodeWithTag("chat_list_presence_chat_list_p1", useUnmergedTree = true).assertDoesNotExist()
  }

  @Test
  fun `chatListScreen renders horizontal story scroll row with own story and contact avatars edge-to-edge`() {
    val myProfile = com.example.data.model.UserProfile(
      uid = "uid_me",
      username = "me",
      displayName = "Me",
      publicKey = "pub_me",
    )
    fun createPreview(username: String, displayName: String) = com.example.data.model.ChatThreadPreview(
      chatId = "chat_$username",
      partnerUid = "uid_$username",
      partnerUsername = username,
      partnerDisplayName = displayName,
      partnerPublicKey = "pub_$username",
      status = com.example.data.model.ChatRequestStatus.ACCEPTED,
      initiatorUid = "uid_$username",
      blockedByMe = false,
      blockedByPartner = false,
      partnerTyping = false,
      unreadCount = 0,
      lastMessagePreview = "Hey from $displayName",
      lastMessageSenderUid = "uid_$username",
      lastMessageStatus = com.example.data.model.MessageStatus.DELIVERED,
      lastMessageTimeMs = System.currentTimeMillis(),
      mipStatus = com.example.data.model.MipStatus.NONE,
      mipSenderUid = "",
      mipNoteDecrypted = "",
      mipUpdatedTimeMs = 0L,
    )

    val chats = listOf(
      createPreview("ayushi", "Ayushi"),
      createPreview("piyush", "Piyush"),
      createPreview("arpita", "Arpita"),
    )

    composeRule.setContent {
      com.example.ui.theme.MioTheme {
        com.example.ui.chats.ChatListScreen(
          myProfile = myProfile,
          chatsState = com.example.data.model.UiState.Success(chats),
          searchResult = null,
          searchError = null,
          isSearching = false,
          actionMessage = null,
          chatWallpaperPath = null,
          contentPadding = androidx.compose.foundation.layout.PaddingValues(),
          onOpenChat = { _, _ -> },
          onDeleteChatHistory = {},
          onSearchExactUsername = {},
          onClearSearch = {},
          onSendChatRequest = {},
          onRespondToRequest = { _, _ -> },
          onRetry = {},
          onDismissActionMessage = {},
        )
      }
    }

    composeRule.onNodeWithTag("own_story_strip_item").assertIsDisplayed()
    composeRule.onNodeWithTag("chat_partner_story_uid_ayushi").assertIsDisplayed()
    composeRule.onNodeWithText("@ayushi", useUnmergedTree = true).assertIsDisplayed()
    composeRule.onNodeWithText("@piyush", useUnmergedTree = true).assertIsDisplayed()
  }

  @Test
  fun `activeCallScreen and minimizedCallBanner show Calling before ack and Ringing after ack`() {
    val statusState = androidx.compose.runtime.mutableStateOf(com.example.data.model.CallStatus.CONNECTING)
    val isOutgoingState = androidx.compose.runtime.mutableStateOf(true)
    val minimizedState = androidx.compose.runtime.mutableStateOf(false)

    composeRule.setContent {
      com.example.ui.theme.MioTheme {
        val state = com.example.data.model.ActiveCallUiState(
          callId = "call_1",
          chatId = "chat_1",
          peerUid = "uid_partner",
          peerName = "Partner",
          peerUsername = "partner",
          isOutgoing = isOutgoingState.value,
          type = com.example.data.model.CallType.AUDIO,
          status = statusState.value,
        )
        if (minimizedState.value) {
          com.example.ui.calls.MinimizedCallBanner(
            callState = state,
            onExpand = {},
            onToggleMic = {},
            onEndCall = {},
          )
        } else {
          com.example.ui.calls.ActiveCallScreen(
            callState = state,
            onToggleMic = {},
            onToggleCamera = {},
            onUpgradeToVideo = {},
            onFlipCamera = {},
            onSelectAudioRoute = {},
            onMinimize = {},
            onEndCall = {},
          )
        }
      }
    }

    // Outgoing before receiver ack -> "Calling..."
    composeRule.onNodeWithText("Calling...").assertIsDisplayed()

    // Outgoing after receiver ack -> "Ringing..."
    statusState.value = com.example.data.model.CallStatus.RINGING
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Ringing...").assertIsDisplayed()

    // Minimized banner mirrors "Ringing" and "Calling"
    minimizedState.value = true
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Ringing • Tap to return to call").assertIsDisplayed()

    statusState.value = com.example.data.model.CallStatus.CONNECTING
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Calling • Tap to return to call").assertIsDisplayed()

    // Incoming answering state -> "Connecting..."
    isOutgoingState.value = false
    minimizedState.value = false
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Connecting...").assertIsDisplayed()
  }

  @Test
  fun `incoming call notification posts full-screen insistent CallStyle alert when allowed and manager acknowledges ringing`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val invite = com.example.data.model.IncomingCallInvite(
      callId = "call_ring_1",
      chatId = "chat_1",
      callerId = "uid_caller",
      callerName = "Maya",
      callerUsername = "maya",
      type = com.example.data.model.CallType.AUDIO,
      status = com.example.data.model.CallStatus.RINGING,
      createdAtMs = System.currentTimeMillis(),
      transport = com.example.data.model.CallTransport.RTDB,
    )

    // Without POST_NOTIFICATIONS permission, showIncomingCallNotification returns false
    org.robolectric.Shadows.shadowOf(app).denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
    com.example.core.notifications.MioNotificationHelper.cancelIncomingCallNotification(app)
    assertFalse(com.example.core.notifications.MioNotificationHelper.showIncomingCallNotification(app, invite))

    // With permission granted, posts insistent CallStyle notification with fullScreenIntent
    org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
    assertTrue(com.example.core.notifications.MioNotificationHelper.showIncomingCallNotification(app, invite))

    val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
    val active = org.robolectric.Shadows.shadowOf(nm).allNotifications
    val posted = active.firstOrNull()
    assertTrue(posted != null)
    assertTrue((posted!!.flags and android.app.Notification.FLAG_INSISTENT) != 0)
    assertTrue(posted.fullScreenIntent != null)
    com.example.core.notifications.MioNotificationHelper.cancelIncomingCallNotification(app)

    // WebRtcCallManager.presentIncomingInviteFromPush sets incoming invite and sends ringing ACK
    val acknowledged = mutableListOf<Pair<String, String>>()
    val fakeSignaling = object : com.example.data.remote.CallSignalingService {
      override fun observeIncomingCalls(myUid: String) =
        kotlinx.coroutines.flow.flowOf<com.example.data.model.IncomingCallInvite?>(null)
      override fun observeCallSession(callId: String) =
        kotlinx.coroutines.flow.flowOf<com.example.data.model.CallSessionSnapshot?>(null)
      override fun observeRemoteCandidates(callId: String, isCallerObservingReceiver: Boolean) =
        kotlinx.coroutines.flow.flowOf<com.example.data.model.IceCandidateSignal>()
      override suspend fun createOutgoingCall(
        callId: String,
        chatId: String,
        callerId: String,
        callerName: String,
        callerUsername: String,
        callerAvatarUrl: String,
        receiverId: String,
        receiverAvatarUrl: String,
        type: com.example.data.model.CallType,
        offer: com.example.data.model.SessionDescriptionSignal,
      ) = Unit
      override suspend fun publishOffer(callId: String, offer: com.example.data.model.SessionDescriptionSignal) = Unit
      override suspend fun publishAnswer(callId: String, receiverId: String, answer: com.example.data.model.SessionDescriptionSignal) = Unit
      override suspend fun pushIceCandidate(callId: String, isFromCaller: Boolean, candidate: com.example.data.model.IceCandidateSignal) = Unit
      override suspend fun updateCallStatus(callId: String, receiverId: String?, status: com.example.data.model.CallStatus) = Unit
      override suspend fun acknowledgeRinging(callId: String, receiverId: String) {
        acknowledged.add(callId to receiverId)
      }
      override suspend fun removeIncomingInvite(userId: String, callId: String) = Unit
      override suspend fun cleanupCallNodes(callId: String, receiverId: String?) = Unit
      override suspend fun armDisconnectCleanup(callId: String, receiverId: String?) = Unit
      override suspend fun disarmDisconnectCleanup(callId: String, receiverId: String?) = Unit
    }

    val manager = com.example.core.calls.WebRtcCallManager(
      context = app,
      signaling = fakeSignaling,
      ownerUid = "uid_receiver",
    )
    manager.presentIncomingInviteFromPush(invite)
    org.robolectric.shadows.ShadowLooper.idleMainLooper()
    assertEquals(invite.callId, manager.incomingInvite.value?.callId)
    assertEquals(listOf("call_ring_1" to "uid_receiver"), acknowledged)
    manager.dispose()
  }

  @Test
  fun `story format validation accepts webp heic jpg png gif and rejects video`(): Unit = runBlocking {
    val app = ApplicationProvider.getApplicationContext<Context>()
    val tempDir = File(app.cacheDir, "story_format_test").apply { mkdirs() }
    val acceptedExts = listOf("webp", "heic", "heif", "jpg", "jpeg", "png", "gif")
    for (ext in acceptedExts) {
      val file = File(tempDir, "sample.$ext").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
      val result = com.example.core.media.StoryGallerySaver.validateStoryImageFormat(app, android.net.Uri.fromFile(file))
      assertTrue("Expected .$ext to be accepted", result.isSuccess)
    }

    val videoUri = android.net.Uri.parse("content://media/external/video/media/99")
    org.robolectric.Shadows.shadowOf(app.contentResolver).registerInputStream(
      videoUri,
      java.io.ByteArrayInputStream(byteArrayOf(0, 0)),
    )
    // Register a mock ContentProvider MIME type via ShadowContentResolver
    val videoFile = File(tempDir, "clip.mp4").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
    val videoResult = com.example.core.media.StoryGallerySaver.validateStoryImageFormat(app, android.net.Uri.fromFile(videoFile))
    assertTrue("Expected .mp4 video to be rejected", videoResult.isFailure)
    tempDir.deleteRecursively()
  }

  @Test
  fun `chatListViewModel receives real-time story updates for both self and accepted partner`() = runBlocking {
    val app = ApplicationProvider.getApplicationContext<Context>()
    val myUid = "uid_story_me"
    val partnerUid = "uid_story_partner"
    val nowMs = System.currentTimeMillis()
    val thread = com.example.data.model.ChatThreadPreview(
      chatId = "${myUid}_$partnerUid",
      partnerUid = partnerUid,
      partnerUsername = "abhijay",
      partnerDisplayName = "Abhijay",
      partnerPublicKey = "pub_partner",
      status = com.example.data.model.ChatRequestStatus.ACCEPTED,
      initiatorUid = myUid,
      blockedByMe = false,
      blockedByPartner = false,
      partnerTyping = false,
      unreadCount = 0,
      lastMessagePreview = "Koi bhi pic",
      lastMessageSenderUid = partnerUid,
      lastMessageStatus = com.example.data.model.MessageStatus.DELIVERED,
      lastMessageTimeMs = nowMs,
      mipStatus = com.example.data.model.MipStatus.NONE,
      mipSenderUid = "",
      mipNoteDecrypted = "",
      mipUpdatedTimeMs = 0L,
    )

    val noopChatService = object : com.example.data.remote.ChatService {
      override fun observeChats(myUid: String) = kotlinx.coroutines.flow.flowOf(listOf(thread))
      override suspend fun findUserByExactUsername(rawUsername: String, myUid: String) =
        Result.success<com.example.data.model.UsernameClaim?>(null)
      override suspend fun sendChatRequest(myProfile: com.example.data.model.UserProfile, target: com.example.data.model.UsernameClaim) =
        Result.success("c")
      override suspend fun respondToChatRequest(chatId: String, accept: Boolean) = Result.success(Unit)
      override fun observeChat(chatId: String, myUid: String) =
        kotlinx.coroutines.flow.flowOf<com.example.data.model.ChatThreadPreview?>(null)
      override fun observeMessages(chatId: String, myUid: String, partnerDisplayName: String, partnerPublicKey: String) =
        kotlinx.coroutines.flow.flowOf(emptyList<com.example.data.model.ChatMessage>())
      override suspend fun sendMessage(
        chat: com.example.data.model.ChatThreadPreview,
        myProfile: com.example.data.model.UserProfile,
        content: com.example.data.model.MessageContent,
        replyQuote: com.example.data.model.ReplyQuote?,
      ) = Result.success(Unit)
      override suspend fun retryFailedMessage(chat: com.example.data.model.ChatThreadPreview, myProfile: com.example.data.model.UserProfile, messageId: String) =
        Result.success(Unit)
      override suspend fun markChatAsRead(
        chatId: String,
        myUid: String,
        unreadMessageIds: List<String>,
        updateLastMessagePreviewStatus: Boolean,
        sendReadReceipt: Boolean,
      ) = Unit
      override suspend fun syncOutgoingReceiptStatus(
        chatId: String,
        myUid: String,
        lastMessageStatus: com.example.data.model.MessageStatus?,
        lastMessageTimeMs: Long,
        partnerLastReadAtMs: Long,
        partnerRepliedAtMs: Long,
        partnerLastDeliveredMessageId: String,
        partnerLastReadMessageId: String,
      ) = Unit
      override suspend fun setTyping(chatId: String, myUid: String, typing: Boolean) = Unit
      override suspend fun acknowledgeIncomingDelivery(chatId: String, myUid: String, partnerPublicKey: String) = Unit
      override suspend fun toggleReaction(chatId: String, messageId: String, myUid: String, emoji: String) = Result.success(Unit)
      override suspend fun deleteMessageForMe(chatId: String, messageId: String, myUid: String) = Result.success(Unit)
      override suspend fun deleteMessageForEveryone(chatId: String, messageId: String, myUid: String) = Result.success(Unit)
      override suspend fun clearChatMessages(chatId: String, myUid: String) = Result.success(Unit)
      override suspend fun cleanupExpiredRelayDocs(myUid: String) = Unit
      override suspend fun blockUser(chatId: String, myUid: String, partnerUid: String, partnerUsername: String) = Result.success(Unit)
      override suspend fun unblockUser(chatId: String, myUid: String, partnerUid: String) = Result.success(Unit)
      override fun observeBlockedUsers(myUid: String) = kotlinx.coroutines.flow.flowOf(emptyList<com.example.data.model.BlockRecord>())
      override suspend fun unblockUserRecord(myUid: String, blockedUid: String) = Result.success(Unit)
      override suspend fun submitReport(myUid: String, reportedUid: String, chatId: String, reason: com.example.data.model.ReportReason, excerpt: String?) = Result.success(Unit)
    }

    val noopPresenceService = object : com.example.data.remote.PresenceService {
      override fun bindPresence(myUid: String, enabled: Boolean) = Unit
      override suspend fun goOfflineAndClear(myUid: String, removeNode: Boolean) = Unit
      override fun observeUserStatus(uid: String) = kotlinx.coroutines.flow.flowOf<com.example.data.model.PresenceStatus?>(null)
      override suspend fun setTyping(chatId: String, myUid: String, typing: Boolean) = Unit
      override fun observeTyping(chatId: String, partnerUid: String) = kotlinx.coroutines.flow.flowOf(false)
    }

    val liveStoriesFlow = kotlinx.coroutines.flow.MutableStateFlow<List<com.example.data.model.OwnerStoryGroup>>(emptyList())
    val observedOwners = mutableListOf<List<String>>()
    val realtimeStoriesService = object : com.example.data.remote.StoriesService {
      override suspend fun fetchActiveStoriesForOwners(ownerUids: List<String>, myUid: String) =
        Result.success(liveStoriesFlow.value)
      override fun observeActiveStoriesForOwners(ownerUids: List<String>, myUid: String): kotlinx.coroutines.flow.Flow<List<com.example.data.model.OwnerStoryGroup>> {
        observedOwners.add(ownerUids)
        return liveStoriesFlow
      }
      override suspend fun createStoryFromFile(profile: com.example.data.model.UserProfile, storyId: String, file: File, fileName: String, mimeType: String) =
        Result.failure<com.example.data.model.StoryItem>(IllegalStateException("Unused"))
      override suspend fun toggleLike(storyId: String, myUid: String) = Result.success(emptyList<String>())
      override suspend fun deleteStory(story: com.example.data.model.StoryItem, myUid: String) = Result.success(Unit)
    }

    val vm = com.example.ui.chats.ChatListViewModel(
      chatService = noopChatService,
      presenceService = noopPresenceService,
      preferences = com.example.data.local.MioPreferences(app),
      currentUserId = myUid,
      storiesService = realtimeStoriesService,
    )

    org.robolectric.shadows.ShadowLooper.idleMainLooper()
    assertTrue(observedOwners.any { it.contains(myUid) && it.contains(partnerUid) })

    val partnerStory = com.example.data.model.StoryItem(
      id = "partner_story_1",
      ownerUid = partnerUid,
      ownerUsername = "abhijay",
      ownerDisplayName = "Abhijay",
      imageUrl = "https://res.cloudinary.com/demo/image/upload/v1/p1.webp",
      cloudinaryPublicId = "mio/p1",
      createdAtMs = nowMs - 1_000L,
      expiresAtMs = nowMs + 86_000_000L,
    )
    liveStoriesFlow.value = listOf(
      com.example.data.model.OwnerStoryGroup(
        ownerUid = partnerUid,
        ownerUsername = "abhijay",
        ownerDisplayName = "Abhijay",
        stories = listOf(partnerStory),
      )
    )
    org.robolectric.shadows.ShadowLooper.idleMainLooper()
    assertEquals(1, vm.storyGroups.value.size)
    assertEquals(partnerUid, vm.storyGroups.value.first().ownerUid)
  }

  @Test
  fun `chat messages anchor to bottom with newest message just above input bar`() {
    val myProfile = com.example.data.model.UserProfile(
      uid = "uid_me",
      username = "me",
      displayName = "Me",
      publicKey = "pub_me",
    )
    val thread = com.example.data.model.ChatThreadPreview(
      chatId = "uid_me_uid_partner",
      partnerUid = "uid_partner",
      partnerUsername = "partner",
      partnerDisplayName = "Partner",
      partnerPublicKey = "pub_partner",
      status = com.example.data.model.ChatRequestStatus.ACCEPTED,
      initiatorUid = "uid_me",
      blockedByMe = false,
      blockedByPartner = false,
      partnerTyping = false,
      unreadCount = 0,
      lastMessagePreview = "Newest",
      lastMessageSenderUid = "uid_me",
      lastMessageStatus = com.example.data.model.MessageStatus.SENT,
      lastMessageTimeMs = 2_000L,
      mipStatus = com.example.data.model.MipStatus.NONE,
      mipSenderUid = "",
      mipNoteDecrypted = "",
      mipUpdatedTimeMs = 0L,
    )
    val messages = listOf(
      com.example.data.model.ChatMessage(
        id = "m_old",
        chatId = thread.chatId,
        senderUid = "uid_partner",
        recipientUid = "uid_me",
        content = com.example.data.model.MessageContent.Text("Earlier hello"),
        status = com.example.data.model.MessageStatus.READ,
        timestampMs = 1_000L,
      ),
      com.example.data.model.ChatMessage(
        id = "m_new",
        chatId = thread.chatId,
        senderUid = "uid_me",
        recipientUid = "uid_partner",
        content = com.example.data.model.MessageContent.Text("Latest hello"),
        status = com.example.data.model.MessageStatus.SENT,
        timestampMs = 2_000L,
      ),
    )

    composeRule.setContent {
      com.example.ui.theme.MioTheme {
        com.example.ui.chats.ChatDetailScreen(
          myProfile = myProfile,
          chatState = com.example.data.model.UiState.Success(thread),
          messagesState = com.example.data.model.UiState.Success(messages),
          replyQuote = null,
          selectedMood = null,
          bannerNotice = null,
          useWallpaperMode = false,
          onBack = {},
          onTextChanged = {},
          onSendMessage = { _, _ -> false },
          onRetryFailedMessage = { _, _ -> },
          onSetReplyQuote = { _, _ -> },
          onClearReplyQuote = {},
          onSelectMood = {},
          onToggleReaction = { _, _ -> },
          onDeleteForMe = {},
          onDeleteForEveryone = {},
          onClearChat = {},
          onRespondToChatInvite = {},
          onBlockPartner = {},
          onUnblockPartner = {},
          onReportPartner = { _, _, _ -> },
          onSendMipLetter = { _, _, _ -> },
          onRespondToMip = { _, _ -> },
          onDismissBanner = {},
          onRetry = {},
        )
      }
    }

    composeRule.waitForIdle()
    val composerBounds = composeRule.onNodeWithTag("message_composer_input").getBoundsInRoot()
    val oldBounds = composeRule.onNodeWithTag("message_bubble_m_old").getBoundsInRoot()
    val newBounds = composeRule.onNodeWithTag("message_bubble_m_new").getBoundsInRoot()

    assertTrue(
      "Expected newest message (${newBounds.bottom}) to sit below older message (${oldBounds.bottom})",
      newBounds.bottom > oldBounds.bottom,
    )
    assertTrue(
      "Expected newest message (${newBounds.bottom}) to be anchored near composer (${composerBounds.top})",
      composerBounds.top - newBounds.bottom < androidx.compose.ui.unit.Dp(120f),
    )
    composeRule.onNodeWithTag("scroll_to_bottom_button").assertDoesNotExist()
  }

  @Test
  fun `scroll down button tracks unreadBelow on incoming when scrolled up and resets on tap, send, and manual scroll`() {
    val myProfile = com.example.data.model.UserProfile(
      uid = "uid_me",
      username = "me",
      displayName = "Me",
      publicKey = "pub_me",
    )
    val thread = com.example.data.model.ChatThreadPreview(
      chatId = "uid_me_uid_partner",
      partnerUid = "uid_partner",
      partnerUsername = "partner",
      partnerDisplayName = "Partner",
      partnerPublicKey = "pub_partner",
      status = com.example.data.model.ChatRequestStatus.ACCEPTED,
      initiatorUid = "uid_me",
      blockedByMe = false,
      blockedByPartner = false,
      partnerTyping = false,
      unreadCount = 0,
      lastMessagePreview = "Msg 24",
      lastMessageSenderUid = "uid_partner",
      lastMessageStatus = com.example.data.model.MessageStatus.READ,
      lastMessageTimeMs = 25_000L,
      mipStatus = com.example.data.model.MipStatus.NONE,
      mipSenderUid = "",
      mipNoteDecrypted = "",
      mipUpdatedTimeMs = 0L,
    )
    val messages = mutableStateListOf<com.example.data.model.ChatMessage>().apply {
      repeat(25) { idx ->
        add(
          com.example.data.model.ChatMessage(
            id = "m_$idx",
            chatId = thread.chatId,
            senderUid = if (idx % 2 == 0) "uid_partner" else "uid_me",
            recipientUid = if (idx % 2 == 0) "uid_me" else "uid_partner",
            content = com.example.data.model.MessageContent.Text("Message number $idx in long thread"),
            status = com.example.data.model.MessageStatus.READ,
            timestampMs = 1_000L + idx * 1_000L,
          )
        )
      }
    }

    composeRule.setContent {
      com.example.ui.theme.MioTheme {
        com.example.ui.chats.ChatDetailScreen(
          myProfile = myProfile,
          chatState = com.example.data.model.UiState.Success(thread),
          messagesState = com.example.data.model.UiState.Success(messages.toList()),
          replyQuote = null,
          selectedMood = null,
          bannerNotice = null,
          useWallpaperMode = false,
          onBack = {},
          onTextChanged = {},
          onSendMessage = { _, rawText ->
            val nextIdx = messages.size
            messages.add(
              com.example.data.model.ChatMessage(
                id = "m_$nextIdx",
                chatId = thread.chatId,
                senderUid = myProfile.uid,
                recipientUid = thread.partnerUid,
                content = com.example.data.model.MessageContent.Text(rawText.trim()),
                status = com.example.data.model.MessageStatus.SENDING,
                timestampMs = 1_000L + nextIdx * 1_000L,
              )
            )
            true
          },
          onRetryFailedMessage = { _, _ -> },
          onSetReplyQuote = { _, _ -> },
          onClearReplyQuote = {},
          onSelectMood = {},
          onToggleReaction = { _, _ -> },
          onDeleteForMe = {},
          onDeleteForEveryone = {},
          onClearChat = {},
          onRespondToChatInvite = {},
          onBlockPartner = {},
          onUnblockPartner = {},
          onReportPartner = { _, _, _ -> },
          onSendMipLetter = { _, _, _ -> },
          onRespondToMip = { _, _ -> },
          onDismissBanner = {},
          onRetry = {},
        )
      }
    }

    // Initially at bottom -> button is hidden
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("message_bubble_m_24").assertIsDisplayed()
    composeRule.onNodeWithTag("scroll_to_bottom_button").assertDoesNotExist()

    // Scroll up into history -> button appears with no unread badge
    composeRule.onNodeWithTag("chat_messages_list").performScrollToIndex(20)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("scroll_to_bottom_button").assertIsDisplayed()
    composeRule.onNodeWithTag("scroll_to_bottom_unread_badge").assertDoesNotExist()

    // Incoming message arrives while scrolled up -> does NOT scroll, badge increments to 1
    messages.add(
      com.example.data.model.ChatMessage(
        id = "m_25",
        chatId = thread.chatId,
        senderUid = "uid_partner",
        recipientUid = "uid_me",
        content = com.example.data.model.MessageContent.Text("Incoming 1"),
        status = com.example.data.model.MessageStatus.READ,
        timestampMs = 26_000L,
      )
    )
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("message_bubble_m_25").assertDoesNotExist()
    composeRule.onNodeWithTag("scroll_to_bottom_unread_badge").assertTextEquals("1")

    // Second incoming message arrives -> badge increments to 2
    messages.add(
      com.example.data.model.ChatMessage(
        id = "m_26",
        chatId = thread.chatId,
        senderUid = "uid_partner",
        recipientUid = "uid_me",
        content = com.example.data.model.MessageContent.Text("Incoming 2"),
        status = com.example.data.model.MessageStatus.READ,
        timestampMs = 27_000L,
      )
    )
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("scroll_to_bottom_unread_badge").assertTextEquals("2")

    // Tapping scroll-down button scrolls to newest message and hides button + clears badge
    composeRule.onNodeWithTag("scroll_to_bottom_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("message_bubble_m_26").assertIsDisplayed()
    composeRule.onNodeWithTag("scroll_to_bottom_button").assertDoesNotExist()

    // Scroll up again, receive incoming, then scroll manually back to bottom -> resets counter & hides button
    composeRule.onNodeWithTag("chat_messages_list").performScrollToIndex(20)
    composeRule.waitForIdle()
    messages.add(
      com.example.data.model.ChatMessage(
        id = "m_27",
        chatId = thread.chatId,
        senderUid = "uid_partner",
        recipientUid = "uid_me",
        content = com.example.data.model.MessageContent.Text("Incoming 3"),
        status = com.example.data.model.MessageStatus.READ,
        timestampMs = 28_000L,
      )
    )
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("scroll_to_bottom_unread_badge").assertTextEquals("1")
    composeRule.onNodeWithTag("chat_messages_list").performScrollToIndex(0)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("scroll_to_bottom_button").assertDoesNotExist()

    // Scroll up again, receive incoming, then send a message -> always scrolls to bottom
    composeRule.onNodeWithTag("chat_messages_list").performScrollToIndex(20)
    composeRule.waitForIdle()
    messages.add(
      com.example.data.model.ChatMessage(
        id = "m_28",
        chatId = thread.chatId,
        senderUid = "uid_partner",
        recipientUid = "uid_me",
        content = com.example.data.model.MessageContent.Text("Incoming 4"),
        status = com.example.data.model.MessageStatus.READ,
        timestampMs = 29_000L,
      )
    )
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("message_composer_input").performTextInput("My reply")
    composeRule.onNodeWithTag("send_message_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("message_bubble_m_29").assertIsDisplayed()
    composeRule.onNodeWithTag("scroll_to_bottom_button").assertDoesNotExist()
  }

  @Test
  fun `delivery status shows Sending, Sent, Delivered, Read only under latest outgoing message`() {
    val myProfile = com.example.data.model.UserProfile(
      uid = "uid_me",
      username = "me",
      displayName = "Me",
      publicKey = "pub_me",
    )
    val thread = com.example.data.model.ChatThreadPreview(
      chatId = "uid_me_uid_partner",
      partnerUid = "uid_partner",
      partnerUsername = "partner",
      partnerDisplayName = "Partner",
      partnerPublicKey = "pub_partner",
      status = com.example.data.model.ChatRequestStatus.ACCEPTED,
      initiatorUid = "uid_me",
      blockedByMe = false,
      blockedByPartner = false,
      partnerTyping = false,
      unreadCount = 0,
      lastMessagePreview = "Second",
      lastMessageSenderUid = "uid_me",
      lastMessageStatus = com.example.data.model.MessageStatus.SENDING,
      lastMessageTimeMs = 2_000L,
      mipStatus = com.example.data.model.MipStatus.NONE,
      mipSenderUid = "",
      mipNoteDecrypted = "",
      mipUpdatedTimeMs = 0L,
    )
    val statusState = androidx.compose.runtime.mutableStateOf(com.example.data.model.MessageStatus.SENDING)

    composeRule.setContent {
      com.example.ui.theme.MioTheme {
        val currentMessages = listOf(
          com.example.data.model.ChatMessage(
            id = "mine_1",
            chatId = thread.chatId,
            senderUid = "uid_me",
            recipientUid = "uid_partner",
            content = com.example.data.model.MessageContent.Text("Older outgoing"),
            status = com.example.data.model.MessageStatus.READ,
            timestampMs = 1_000L,
          ),
          com.example.data.model.ChatMessage(
            id = "mine_2",
            chatId = thread.chatId,
            senderUid = "uid_me",
            recipientUid = "uid_partner",
            content = com.example.data.model.MessageContent.Text("Latest outgoing"),
            status = statusState.value,
            timestampMs = 2_000L,
          ),
          com.example.data.model.ChatMessage(
            id = "partner_3",
            chatId = thread.chatId,
            senderUid = "uid_partner",
            recipientUid = "uid_me",
            content = com.example.data.model.MessageContent.Text("Partner reply"),
            status = com.example.data.model.MessageStatus.READ,
            timestampMs = 3_000L,
          ),
        )
        com.example.ui.chats.ChatDetailScreen(
          myProfile = myProfile,
          chatState = com.example.data.model.UiState.Success(thread),
          messagesState = com.example.data.model.UiState.Success(currentMessages),
          replyQuote = null,
          selectedMood = null,
          bannerNotice = null,
          readReceiptsEnabled = true,
          useWallpaperMode = false,
          onBack = {},
          onTextChanged = {},
          onSendMessage = { _, _ -> false },
          onRetryFailedMessage = { _, _ -> },
          onSetReplyQuote = { _, _ -> },
          onClearReplyQuote = {},
          onSelectMood = {},
          onToggleReaction = { _, _ -> },
          onDeleteForMe = {},
          onDeleteForEveryone = {},
          onClearChat = {},
          onRespondToChatInvite = {},
          onBlockPartner = {},
          onUnblockPartner = {},
          onReportPartner = { _, _, _ -> },
          onSendMipLetter = { _, _, _ -> },
          onRespondToMip = { _, _ -> },
          onDismissBanner = {},
          onRetry = {},
        )
      }
    }

    composeRule.waitForIdle()
    composeRule.onNodeWithTag("message_status_mine_1").assertDoesNotExist()
    composeRule.onNodeWithTag("message_status_partner_3").assertDoesNotExist()
    composeRule.onNodeWithTag("message_status_mine_2").assertTextEquals("Sending")

    statusState.value = com.example.data.model.MessageStatus.SENT
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("message_status_mine_2").assertTextEquals("Sent")

    statusState.value = com.example.data.model.MessageStatus.DELIVERED
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("message_status_mine_2").assertTextEquals("Delivered")

    statusState.value = com.example.data.model.MessageStatus.READ
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("message_status_mine_2").assertTextEquals("Read")
  }

  @Test
  fun `partner typing thought bubble animates on left side of chat messages and updates with typing state`() {
    val myProfile = com.example.data.model.UserProfile(
      uid = "uid_me",
      username = "me",
      displayName = "Me",
      publicKey = "pub_me",
    )
    val baseThread = com.example.data.model.ChatThreadPreview(
      chatId = "uid_me_uid_partner",
      partnerUid = "uid_partner",
      partnerUsername = "partner",
      partnerDisplayName = "Partner",
      partnerPublicKey = "pub_partner",
      status = com.example.data.model.ChatRequestStatus.ACCEPTED,
      initiatorUid = "uid_partner",
      blockedByMe = false,
      blockedByPartner = false,
      partnerTyping = false,
      unreadCount = 0,
      lastMessagePreview = "Hey",
      lastMessageSenderUid = "uid_partner",
      lastMessageStatus = com.example.data.model.MessageStatus.READ,
      lastMessageTimeMs = 1_000L,
      mipStatus = com.example.data.model.MipStatus.NONE,
      mipSenderUid = "",
      mipNoteDecrypted = "",
      mipUpdatedTimeMs = 0L,
    )
    val threadState = androidx.compose.runtime.mutableStateOf(baseThread)
    val testMessages = listOf(
      com.example.data.model.ChatMessage(
        id = "msg_1",
        chatId = baseThread.chatId,
        senderUid = "uid_partner",
        recipientUid = "uid_me",
        content = com.example.data.model.MessageContent.Text("Hey sweetheart!"),
        status = com.example.data.model.MessageStatus.READ,
        timestampMs = 1_000L,
      )
    )

    composeRule.setContent {
      com.example.ui.theme.MioTheme {
        com.example.ui.chats.ChatDetailScreen(
          myProfile = myProfile,
          chatState = com.example.data.model.UiState.Success(threadState.value),
          messagesState = com.example.data.model.UiState.Success(testMessages),
          replyQuote = null,
          selectedMood = null,
          bannerNotice = null,
          readReceiptsEnabled = true,
          useWallpaperMode = false,
          onBack = {},
          onTextChanged = {},
          onSendMessage = { _, _ -> false },
          onRetryFailedMessage = { _, _ -> },
          onSetReplyQuote = { _, _ -> },
          onClearReplyQuote = {},
          onSelectMood = {},
          onToggleReaction = { _, _ -> },
          onDeleteForMe = {},
          onDeleteForEveryone = {},
          onClearChat = {},
          onRespondToChatInvite = {},
          onBlockPartner = {},
          onUnblockPartner = {},
          onReportPartner = { _, _, _ -> },
          onSendMipLetter = { _, _, _ -> },
          onRespondToMip = { _, _ -> },
          onDismissBanner = {},
          onRetry = {},
        )
      }
    }

    composeRule.waitForIdle()
    // Initially not typing -> bubble does not exist
    composeRule.onNodeWithTag("chat_partner_typing_indicator").assertDoesNotExist()

    // Partner starts typing -> thought bubble indicator appears on left side
    threadState.value = baseThread.copy(partnerTyping = true)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("chat_partner_typing_indicator").assertIsDisplayed()
    composeRule.onNodeWithTag("partner_typing_bubble").assertIsDisplayed()

    // Partner stops typing -> bubble indicator disappears
    threadState.value = baseThread.copy(partnerTyping = false)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("chat_partner_typing_indicator").assertDoesNotExist()
  }

  @Test
  fun `ime insets lift composer and newest message when at bottom without jumping when scrolled up`() {
    val myProfile = com.example.data.model.UserProfile(
      uid = "uid_me",
      username = "me",
      displayName = "Me",
      publicKey = "pub_me",
    )
    val thread = com.example.data.model.ChatThreadPreview(
      chatId = "uid_me_uid_partner",
      partnerUid = "uid_partner",
      partnerUsername = "partner",
      partnerDisplayName = "Partner",
      partnerPublicKey = "pub_partner",
      status = com.example.data.model.ChatRequestStatus.ACCEPTED,
      initiatorUid = "uid_me",
      blockedByMe = false,
      blockedByPartner = false,
      partnerTyping = false,
      unreadCount = 0,
      lastMessagePreview = "Msg 24",
      lastMessageSenderUid = "uid_me",
      lastMessageStatus = com.example.data.model.MessageStatus.SENT,
      lastMessageTimeMs = 25_000L,
      mipStatus = com.example.data.model.MipStatus.NONE,
      mipSenderUid = "",
      mipNoteDecrypted = "",
      mipUpdatedTimeMs = 0L,
    )
    val messages = List(25) { idx ->
      com.example.data.model.ChatMessage(
        id = "m_$idx",
        chatId = thread.chatId,
        senderUid = if (idx % 2 == 0) "uid_partner" else "uid_me",
        recipientUid = if (idx % 2 == 0) "uid_me" else "uid_partner",
        content = com.example.data.model.MessageContent.Text("Message $idx"),
        status = com.example.data.model.MessageStatus.READ,
        timestampMs = 1_000L + idx * 1_000L,
      )
    }
    lateinit var hostView: android.view.View

    composeRule.setContent {
      hostView = androidx.compose.ui.platform.LocalView.current
      com.example.ui.theme.MioTheme {
        com.example.ui.chats.ChatDetailScreen(
          myProfile = myProfile,
          chatState = com.example.data.model.UiState.Success(thread),
          messagesState = com.example.data.model.UiState.Success(messages),
          replyQuote = null,
          selectedMood = null,
          bannerNotice = null,
          useWallpaperMode = false,
          onBack = {},
          onTextChanged = {},
          onSendMessage = { _, _ -> false },
          onRetryFailedMessage = { _, _ -> },
          onSetReplyQuote = { _, _ -> },
          onClearReplyQuote = {},
          onSelectMood = {},
          onToggleReaction = { _, _ -> },
          onDeleteForMe = {},
          onDeleteForEveryone = {},
          onClearChat = {},
          onRespondToChatInvite = {},
          onBlockPartner = {},
          onUnblockPartner = {},
          onReportPartner = { _, _, _ -> },
          onSendMipLetter = { _, _, _ -> },
          onRespondToMip = { _, _ -> },
          onDismissBanner = {},
          onRetry = {},
        )
      }
    }

    composeRule.waitForIdle()
    val composerBeforeIme = composeRule.onNodeWithTag("message_composer_input").getBoundsInRoot()
    val newestBeforeIme = composeRule.onNodeWithTag("message_bubble_m_24").getBoundsInRoot()

    // Dispatch IME bottom inset while at bottom -> composer and newest message rise together
    val imeInsets = androidx.core.view.WindowInsetsCompat.Builder()
      .setInsets(
        androidx.core.view.WindowInsetsCompat.Type.ime(),
        androidx.core.graphics.Insets.of(0, 0, 0, 120),
      )
      .build()
    composeRule.runOnUiThread {
      androidx.core.view.ViewCompat.dispatchApplyWindowInsets(hostView, imeInsets)
    }
    composeRule.waitForIdle()

    val composerAfterIme = composeRule.onNodeWithTag("message_composer_input").getBoundsInRoot()
    val newestAfterIme = composeRule.onNodeWithTag("message_bubble_m_24").getBoundsInRoot()
    assertTrue(
      "Expected composer to rise above IME (${composerAfterIme.bottom} < ${composerBeforeIme.bottom})",
      composerAfterIme.bottom < composerBeforeIme.bottom,
    )
    assertTrue(
      "Expected newest message to remain visible and rise above IME (${newestAfterIme.bottom} < ${newestBeforeIme.bottom})",
      newestAfterIme.bottom < newestBeforeIme.bottom,
    )
    composeRule.onNodeWithTag("message_bubble_m_24").assertIsDisplayed()

    // Close IME, scroll up into history, then re-open IME -> list must NOT jump to bottom
    val emptyInsets = androidx.core.view.WindowInsetsCompat.Builder()
      .setInsets(
        androidx.core.view.WindowInsetsCompat.Type.ime(),
        androidx.core.graphics.Insets.NONE,
      )
      .build()
    composeRule.runOnUiThread {
      androidx.core.view.ViewCompat.dispatchApplyWindowInsets(hostView, emptyInsets)
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("chat_messages_list").performScrollToIndex(20)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("message_bubble_m_24").assertDoesNotExist()
    composeRule.onNodeWithTag("scroll_to_bottom_button").assertIsDisplayed()

    composeRule.runOnUiThread {
      androidx.core.view.ViewCompat.dispatchApplyWindowInsets(hostView, imeInsets)
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("message_bubble_m_24").assertDoesNotExist()
    composeRule.onNodeWithTag("scroll_to_bottom_button").assertIsDisplayed()
  }

  @Test
  @Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
  fun `chatListScreen top wallpaper header covers 40 percent of screen preserves usernames and places title half cm above circles`() {
    val myProfile = com.example.data.model.UserProfile(
      uid = "uid_me",
      username = "me",
      displayName = "Me",
      publicKey = "pub_me",
    )
    fun createPreview(username: String, displayName: String) = com.example.data.model.ChatThreadPreview(
      chatId = "chat_$username",
      partnerUid = "uid_$username",
      partnerUsername = username,
      partnerDisplayName = displayName,
      partnerPublicKey = "pub_$username",
      status = com.example.data.model.ChatRequestStatus.ACCEPTED,
      initiatorUid = "uid_$username",
      blockedByMe = false,
      blockedByPartner = false,
      partnerTyping = false,
      unreadCount = 0,
      lastMessagePreview = "Hey from $displayName",
      lastMessageSenderUid = "uid_$username",
      lastMessageStatus = com.example.data.model.MessageStatus.DELIVERED,
      lastMessageTimeMs = System.currentTimeMillis(),
      mipStatus = com.example.data.model.MipStatus.NONE,
      mipSenderUid = "",
      mipNoteDecrypted = "",
      mipUpdatedTimeMs = 0L,
    )

    val chats = listOf(
      createPreview("piyush", "Piyush"),
      createPreview("ayushi", "Ayushi"),
      createPreview("arpita", "Arpita"),
    )

    lateinit var hostView: android.view.View
    composeRule.setContent {
      hostView = androidx.compose.ui.platform.LocalView.current
      com.example.ui.theme.MioTheme {
        com.example.ui.chats.ChatListScreen(
          myProfile = myProfile,
          chatsState = com.example.data.model.UiState.Success(chats),
          searchResult = null,
          searchError = null,
          isSearching = false,
          actionMessage = null,
          chatWallpaperPath = null,
          contentPadding = androidx.compose.foundation.layout.PaddingValues(),
          onOpenChat = { _, _ -> },
          onDeleteChatHistory = {},
          onSearchExactUsername = {},
          onClearSearch = {},
          onSendChatRequest = {},
          onRespondToRequest = { _, _ -> },
          onRetry = {},
          onDismissActionMessage = {},
        )
      }
    }

    composeRule.waitForIdle()
    val statusBarPx = (44f * composeRule.density.density).toInt()
    val statusBarInsets = androidx.core.view.WindowInsetsCompat.Builder()
      .setInsets(
        androidx.core.view.WindowInsetsCompat.Type.statusBars(),
        androidx.core.graphics.Insets.of(0, statusBarPx, 0, 0),
      )
      .build()
    composeRule.runOnUiThread {
      androidx.core.view.ViewCompat.dispatchApplyWindowInsets(hostView, statusBarInsets)
    }
    composeRule.waitForIdle()

    val headerBounds = composeRule.onNodeWithTag("chat_list_top_header_card").getBoundsInRoot()
    val titleBounds = composeRule.onNodeWithTag("chat_list_header_title", useUnmergedTree = true).getBoundsInRoot()
    val ownStoryBounds = composeRule.onNodeWithTag("own_story_strip_item", useUnmergedTree = true).getBoundsInRoot()
    val yourStoryBounds = composeRule.onNodeWithTag("your_story_label_row", useUnmergedTree = true).getBoundsInRoot()

    // 1. Header card starts at the very top and covers 40% of the 915dp screen (366dp)
    val expectedHeightDp = 915f * 0.40f
    val actualHeightDp = (headerBounds.bottom - headerBounds.top).value
    assertEquals(expectedHeightDp, actualHeightDp, 2.0f)
    assertEquals(0f, headerBounds.top.value, 1.0f)

    // 2. Title starts cleanly below the 44dp status bar inset
    assertTrue(
      "Expected header title top (${titleBounds.top.value} dp) below 44dp status bar",
      titleBounds.top.value >= 44f,
    )

    // 3. Usernames remain visible and unclipped inside the header card
    composeRule.onNodeWithText("Your Story", useUnmergedTree = true).assertIsDisplayed()
    composeRule.onNodeWithText("@piyush", useUnmergedTree = true).assertIsDisplayed()
    composeRule.onNodeWithText("@ayushi", useUnmergedTree = true).assertIsDisplayed()
    assertTrue(
      "Expected Your Story label bottom (${yourStoryBounds.bottom}) to be inside header bottom (${headerBounds.bottom})",
      yourStoryBounds.bottom <= headerBounds.bottom,
    )

    // 4. "Let's Stay Connected" sits ~0.3 cm (~19dp) directly above the 66dp story circles
    val circleTop = ownStoryBounds.top.value + 6f
    val gapFromTitle = circleTop - titleBounds.bottom.value
    assertEquals(
      "Expected ~0.3cm (~19dp) gap between title bottom and story circle top, got $gapFromTitle dp",
      19.0f,
      gapFromTitle,
      2.0f,
    )
  }

  @Test
  fun `message send and receive haptic wav assets are bundled as valid riff wave files`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    listOf(R.raw.mio_msg_send, R.raw.mio_msg_receive).forEach { resId ->
      context.resources.openRawResource(resId).use { input ->
        val bytes = input.readBytes()
        assertTrue("Expected non-empty wave resource $resId", bytes.size > 44)
        assertEquals("RIFF", String(bytes.copyOfRange(0, 4), Charsets.US_ASCII))
        assertEquals("WAVE", String(bytes.copyOfRange(8, 12), Charsets.US_ASCII))
      }
    }
  }

  @Test
  fun `moodFeedbackManager silences sounds in silent and vibrate modes and dnd`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
    val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
    val shadowNm = org.robolectric.Shadows.shadowOf(notificationManager)
    val manager = MoodFeedbackManager(context)

    try {
      shadowNm.setNotificationPolicyAccessGranted(true)
      audioManager.ringerMode = android.media.AudioManager.RINGER_MODE_NORMAL
      notificationManager.setInterruptionFilter(android.app.NotificationManager.INTERRUPTION_FILTER_ALL)
      assertTrue(manager.canPlaySound())
      assertTrue(manager.canPlayHaptic())

      // Vibrate mode: sound MUST be silent, subtle haptic still allowed
      audioManager.ringerMode = android.media.AudioManager.RINGER_MODE_VIBRATE
      assertFalse(manager.canPlaySound())
      assertTrue(manager.canPlayHaptic())

      // Silent mode: both sound and haptic MUST be suppressed
      audioManager.ringerMode = android.media.AudioManager.RINGER_MODE_SILENT
      assertFalse(manager.canPlaySound())
      assertFalse(manager.canPlayHaptic())

      // DND Total Silence suppresses sound & haptic even if ringerMode is normal
      audioManager.ringerMode = android.media.AudioManager.RINGER_MODE_NORMAL
      notificationManager.setInterruptionFilter(android.app.NotificationManager.INTERRUPTION_FILTER_NONE)
      assertFalse(manager.canPlaySound())
      assertFalse(manager.canPlayHaptic())

      // DND Alarms Only suppresses message sound
      notificationManager.setInterruptionFilter(android.app.NotificationManager.INTERRUPTION_FILTER_ALARMS)
      assertFalse(manager.canPlaySound())
      assertTrue(manager.canPlayHaptic())

      // Calling feedback methods under all modes & after release must never crash
      for (mode in listOf(
        android.media.AudioManager.RINGER_MODE_NORMAL,
        android.media.AudioManager.RINGER_MODE_VIBRATE,
        android.media.AudioManager.RINGER_MODE_SILENT,
      )) {
        audioManager.ringerMode = mode
        manager.playMessageSentFeedback(hapticsEnabled = true, soundsEnabled = true)
        manager.playMessageReceivedFeedback(hapticsEnabled = true, soundsEnabled = true)
      }
      manager.release()
      manager.playMessageSentFeedback()
      manager.playMessageReceivedFeedback()
    } finally {
      audioManager.ringerMode = android.media.AudioManager.RINGER_MODE_NORMAL
      notificationManager.setInterruptionFilter(android.app.NotificationManager.INTERRUPTION_FILTER_ALL)
    }
  }

  @Test
  fun `chatDetailViewModel triggers message send and receive feedback appropriately`() = runBlocking {
    val app = ApplicationProvider.getApplicationContext<Context>()

    class RecordingFeedbackManager : MoodFeedbackManager(app) {
      val sentCalls = mutableListOf<Pair<Boolean, Boolean>>()
      val receivedCalls = mutableListOf<Pair<Boolean, Boolean>>()
      val moodCalls = mutableListOf<Triple<CatMood, Boolean, Boolean>>()

      override fun playMessageSentFeedback(hapticsEnabled: Boolean, soundsEnabled: Boolean) {
        sentCalls += (hapticsEnabled to soundsEnabled)
      }

      override fun playMessageReceivedFeedback(hapticsEnabled: Boolean, soundsEnabled: Boolean) {
        receivedCalls += (hapticsEnabled to soundsEnabled)
      }

      override fun triggerMoodFeedback(mood: CatMood, hapticsEnabled: Boolean, soundsEnabled: Boolean) {
        moodCalls += Triple(mood, hapticsEnabled, soundsEnabled)
      }
    }

    val recordingFeedback = RecordingFeedbackManager()
    val settingsFlow = kotlinx.coroutines.flow.MutableStateFlow(
      com.example.data.local.MioUserSettings(hapticsEnabled = true, soundsEnabled = true),
    )
    val thread = com.example.data.model.ChatThreadPreview(
      chatId = "chat_fb",
      partnerUid = "uid_2",
      partnerUsername = "partner",
      partnerDisplayName = "Partner",
      partnerPublicKey = "pub_2",
      status = com.example.data.model.ChatRequestStatus.ACCEPTED,
      initiatorUid = "uid_1",
      blockedByMe = false,
      blockedByPartner = false,
      partnerTyping = false,
      unreadCount = 0,
      lastMessagePreview = "Hi",
      lastMessageSenderUid = "uid_2",
      lastMessageStatus = com.example.data.model.MessageStatus.DELIVERED,
      lastMessageTimeMs = 1_000L,
      mipStatus = com.example.data.model.MipStatus.NONE,
      mipSenderUid = "",
      mipNoteDecrypted = "",
      mipUpdatedTimeMs = 0L,
    )
    val initialMsg = com.example.data.model.ChatMessage(
      id = "m_hist",
      chatId = "chat_fb",
      senderUid = "uid_2",
      recipientUid = "uid_1",
      content = com.example.data.model.MessageContent.Text("History"),
      status = com.example.data.model.MessageStatus.READ,
      timestampMs = 500L,
    )
    val messagesFlow = kotlinx.coroutines.flow.MutableStateFlow(listOf(initialMsg))

    val fakeChatService = object : com.example.data.remote.ChatService {
      override fun observeChats(myUid: String) = kotlinx.coroutines.flow.flowOf(emptyList<com.example.data.model.ChatThreadPreview>())
      override suspend fun cleanupExpiredRelayDocs(myUid: String) = Unit
      override fun observeChat(chatId: String, myUid: String) = kotlinx.coroutines.flow.flowOf<com.example.data.model.ChatThreadPreview?>(thread)
      override fun observeMessages(chatId: String, myUid: String, partnerDisplayName: String, partnerPublicKey: String) = messagesFlow
      override suspend fun findUserByExactUsername(rawUsername: String, myUid: String) = Result.success<com.example.data.model.UsernameClaim?>(null)
      override suspend fun sendChatRequest(myProfile: com.example.data.model.UserProfile, target: com.example.data.model.UsernameClaim) = Result.success("chat_fb")
      override suspend fun respondToChatRequest(chatId: String, accept: Boolean) = Result.success(Unit)
      override suspend fun sendMessage(chat: com.example.data.model.ChatThreadPreview, myProfile: com.example.data.model.UserProfile, content: com.example.data.model.MessageContent, replyQuote: com.example.data.model.ReplyQuote?) = Result.success(Unit)
      override suspend fun retryFailedMessage(chat: com.example.data.model.ChatThreadPreview, myProfile: com.example.data.model.UserProfile, messageId: String) = Result.success(Unit)
      override suspend fun markChatAsRead(chatId: String, myUid: String, unreadMessageIds: List<String>, updateLastMessagePreviewStatus: Boolean, sendReadReceipt: Boolean) = Unit
      override suspend fun syncOutgoingReceiptStatus(chatId: String, myUid: String, lastMessageStatus: com.example.data.model.MessageStatus?, lastMessageTimeMs: Long, partnerLastReadAtMs: Long, partnerRepliedAtMs: Long, partnerLastDeliveredMessageId: String, partnerLastReadMessageId: String) = Unit
      override suspend fun setTyping(chatId: String, myUid: String, typing: Boolean) = Unit
      override suspend fun acknowledgeIncomingDelivery(chatId: String, myUid: String, partnerPublicKey: String) = Unit
      override suspend fun toggleReaction(chatId: String, messageId: String, myUid: String, emoji: String) = Result.success(Unit)
      override suspend fun deleteMessageForMe(chatId: String, messageId: String, myUid: String) = Result.success(Unit)
      override suspend fun deleteMessageForEveryone(chatId: String, messageId: String, myUid: String) = Result.success(Unit)
      override suspend fun clearChatMessages(chatId: String, myUid: String) = Result.success(Unit)
      override suspend fun blockUser(chatId: String, myUid: String, partnerUid: String, partnerUsername: String) = Result.success(Unit)
      override suspend fun unblockUser(chatId: String, myUid: String, partnerUid: String) = Result.success(Unit)
      override fun observeBlockedUsers(myUid: String) = kotlinx.coroutines.flow.flowOf(emptyList<com.example.data.model.BlockRecord>())
      override suspend fun unblockUserRecord(myUid: String, blockedUid: String) = Result.success(Unit)
      override suspend fun submitReport(myUid: String, reportedUid: String, chatId: String, reason: com.example.data.model.ReportReason, excerpt: String?) = Result.success(Unit)
    }
    val noopPresence = object : com.example.data.remote.PresenceService {
      override fun bindPresence(myUid: String, enabled: Boolean) = Unit
      override suspend fun goOfflineAndClear(myUid: String, removeNode: Boolean) = Unit
      override fun observeUserStatus(uid: String) = kotlinx.coroutines.flow.flowOf<com.example.data.model.PresenceStatus?>(null)
      override suspend fun setTyping(chatId: String, myUid: String, typing: Boolean) = Unit
      override fun observeTyping(chatId: String, partnerUid: String) = kotlinx.coroutines.flow.flowOf(false)
    }
    val noopMip = object : com.example.data.remote.MipService {
      override suspend fun sendMipLetter(chat: com.example.data.model.ChatThreadPreview, myProfile: com.example.data.model.UserProfile, note: String) = Result.success(Unit)
      override suspend fun respondToMipLetter(chatId: String, myProfile: com.example.data.model.UserProfile, partnerUid: String, accept: Boolean) = Result.success(Unit)
      override suspend fun unlinkMip(chatId: String, myProfile: com.example.data.model.UserProfile) = Result.success(Unit)
    }
    val settingsStore = object : com.example.data.local.UserSettingsStore {
      override val settings = settingsFlow
    }

    val vm = com.example.ui.chats.ChatDetailViewModel(
      chatService = fakeChatService,
      presenceService = noopPresence,
      mipService = noopMip,
      moodFeedbackManager = recordingFeedback,
      preferences = settingsStore,
      chatId = "chat_fb",
      currentUserId = "uid_1",
    )

    val myProfile = com.example.data.model.UserProfile(uid = "uid_1", username = "me", displayName = "Me", publicKey = "pub_1")
    val chatJob = launch { vm.chatState.collect {} }
    val messagesJob = launch { vm.messagesState.collect {} }
    try {
      kotlinx.coroutines.yield()
      org.robolectric.shadows.ShadowLooper.idleMainLooper()
      kotlinx.coroutines.yield()
      org.robolectric.shadows.ShadowLooper.idleMainLooper()

      // Initial history sync should not trigger receive chime
      assertEquals(0, recordingFeedback.receivedCalls.size)
      assertEquals(0, recordingFeedback.moodCalls.size)

      // Sending a text message triggers sent feedback
      assertTrue(vm.sendMessage(thread, myProfile, "Hey there"))
      org.robolectric.shadows.ShadowLooper.idleMainLooper()
      assertEquals(listOf(true to true), recordingFeedback.sentCalls)

      // Sending a voice note with an existing file triggers sent feedback with updated prefs
      settingsFlow.value = com.example.data.local.MioUserSettings(hapticsEnabled = true, soundsEnabled = false)
      val voiceFile = File(app.cacheDir, "voice_feedback_test.m4a").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
      try {
        vm.sendVoiceNote(thread, myProfile, voiceFile)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertEquals(listOf(true to true, true to false), recordingFeedback.sentCalls)
      } finally {
        voiceFile.delete()
      }

      // Own outgoing echo does NOT trigger receive feedback
      settingsFlow.value = com.example.data.local.MioUserSettings(hapticsEnabled = true, soundsEnabled = true)
      messagesFlow.value = messagesFlow.value + com.example.data.model.ChatMessage(
        id = "m_own_echo",
        chatId = "chat_fb",
        senderUid = "uid_1",
        recipientUid = "uid_2",
        content = com.example.data.model.MessageContent.Text("Hey there"),
        status = com.example.data.model.MessageStatus.SENT,
        timestampMs = 1_500L,
      )
      kotlinx.coroutines.yield()
      org.robolectric.shadows.ShadowLooper.idleMainLooper()
      assertEquals(0, recordingFeedback.receivedCalls.size)

      // New incoming partner text batch triggers receive feedback once
      messagesFlow.value = messagesFlow.value + listOf(
        com.example.data.model.ChatMessage(
          id = "m_partner_1",
          chatId = "chat_fb",
          senderUid = "uid_2",
          recipientUid = "uid_1",
          content = com.example.data.model.MessageContent.Text("Hi!"),
          status = com.example.data.model.MessageStatus.DELIVERED,
          timestampMs = 2_000L,
        ),
        com.example.data.model.ChatMessage(
          id = "m_partner_2",
          chatId = "chat_fb",
          senderUid = "uid_2",
          recipientUid = "uid_1",
          content = com.example.data.model.MessageContent.Voice("", 1_200L),
          status = com.example.data.model.MessageStatus.DELIVERED,
          timestampMs = 2_100L,
        ),
      )
      kotlinx.coroutines.yield()
      org.robolectric.shadows.ShadowLooper.idleMainLooper()
      assertEquals(listOf(true to true), recordingFeedback.receivedCalls)

      // New incoming partner mood triggers mood feedback
      messagesFlow.value = messagesFlow.value + com.example.data.model.ChatMessage(
        id = "m_partner_mood",
        chatId = "chat_fb",
        senderUid = "uid_2",
        recipientUid = "uid_1",
        content = com.example.data.model.MessageContent.Mood(CatMood.HAPPY, "Happy"),
        status = com.example.data.model.MessageStatus.DELIVERED,
        timestampMs = 2_500L,
      )
      kotlinx.coroutines.yield()
      org.robolectric.shadows.ShadowLooper.idleMainLooper()
      assertEquals(listOf(Triple(CatMood.HAPPY, true, true)), recordingFeedback.moodCalls)
    } finally {
      chatJob.cancel()
      messagesJob.cancel()
    }
  }

  @Test
  fun `bottom bar lens slide from Search to Calls lands on Calls even when scrub updates route`() {
    var activeTab = com.example.ui.components.MioDiscreteTab.SEARCH
    val currentRouteState = androidx.compose.runtime.mutableStateOf(activeTab.route)

    composeRule.setContent {
      com.example.ui.theme.MioTheme {
        androidx.compose.foundation.layout.Box(
          modifier = androidx.compose.ui.Modifier.fillMaxSize()
        ) {
          com.example.ui.components.MioDiscreteBottomBar(
            currentRoute = currentRouteState.value,
            chatBadgeCount = 0,
            onTabSelected = { tab ->
              activeTab = tab
              currentRouteState.value = tab.route
            },
            onScrubTabFraction = { fraction ->
              val idx = kotlin.math.round(fraction).toInt().coerceIn(0, com.example.ui.components.MioDiscreteTab.entries.lastIndex)
              currentRouteState.value = com.example.ui.components.MioDiscreteTab.entries[idx].route
            },
            modifier = androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.BottomCenter),
          )
        }
      }
    }
    composeRule.waitForIdle()

    val searchBounds = composeRule.onNodeWithTag("nav_search").getBoundsInRoot()
    val callsBounds = composeRule.onNodeWithTag("nav_calls").getBoundsInRoot()
    val rootNode = composeRule.onNodeWithTag("nav_search")
    val searchCenterX = (searchBounds.left + searchBounds.right) / 2f
    val callsCenterX = (callsBounds.left + callsBounds.right) / 2f
    val centerY = (searchBounds.top + searchBounds.bottom) / 2f

    rootNode.performTouchInput {
      val localStart = androidx.compose.ui.geometry.Offset(width / 2f, height / 2f)
      val deltaX = with(this) { (callsCenterX - searchCenterX).toPx() }
      down(localStart)
      moveBy(androidx.compose.ui.geometry.Offset(deltaX * 0.5f, 8f))
      moveBy(androidx.compose.ui.geometry.Offset(deltaX * 0.5f, -6f))
      up()
    }
    composeRule.waitForIdle()

    assertEquals(com.example.ui.components.MioDiscreteTab.CALLS, activeTab)
    assertEquals(com.example.ui.components.MioDiscreteTab.CALLS.route, currentRouteState.value)
  }

  @Test
  fun `horizontal swipe starting on LiquidGlassSearchPill does not swipe HorizontalPager tab`() {
    var settledPage = 1
    composeRule.setContent {
      com.example.ui.theme.MioTheme {
        val pagerState = androidx.compose.foundation.pager.rememberPagerState(
          initialPage = 1,
          pageCount = { 4 },
        )
        settledPage = pagerState.currentPage
        androidx.compose.foundation.pager.HorizontalPager(
          state = pagerState,
          modifier = androidx.compose.ui.Modifier.fillMaxSize(),
        ) { page ->
          if (page == 1) {
            androidx.compose.foundation.layout.Box(
              modifier = androidx.compose.ui.Modifier
                .fillMaxSize()
                .padding(androidx.compose.ui.unit.Dp(20f)),
            ) {
              com.example.ui.components.LiquidGlassSearchPill(
                query = "",
                onQueryChange = {},
                onClear = {},
                placeholder = "Search name or @username...",
                inputTestTag = "search_pill_swipe_test",
              )
            }
          } else {
            androidx.compose.foundation.layout.Box(modifier = androidx.compose.ui.Modifier.fillMaxSize())
          }
        }
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("search_pill_swipe_test").performTouchInput {
      val start = androidx.compose.ui.geometry.Offset(width * 0.2f, height * 0.5f)
      down(start)
      moveBy(androidx.compose.ui.geometry.Offset(220f, 0f))
      moveBy(androidx.compose.ui.geometry.Offset(220f, 0f))
      up()
    }
    composeRule.waitForIdle()

    assertEquals(1, settledPage)
  }

  @Test
  fun `bottom bar tracks pagerPosition smoothly with backdropLayer when isPagerScrolling is true`() {
    val pagerPosState = androidx.compose.runtime.mutableFloatStateOf(1f)
    val isPagerScrollingState = androidx.compose.runtime.mutableStateOf(false)

    composeRule.setContent {
      com.example.ui.theme.MioTheme {
        val backdropLayer = androidx.compose.ui.graphics.rememberGraphicsLayer()
        androidx.compose.foundation.layout.Box(
          modifier = androidx.compose.ui.Modifier.fillMaxSize()
        ) {
          com.example.ui.components.MioDiscreteBottomBar(
            currentRoute = com.example.ui.components.MioDiscreteTab.SEARCH.route,
            chatBadgeCount = 0,
            onTabSelected = {},
            backdropLayer = backdropLayer,
            pagerPosition = pagerPosState.floatValue,
            isPagerScrolling = isPagerScrollingState.value,
            modifier = androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.BottomCenter),
          )
        }
      }
    }
    composeRule.waitForIdle()

    isPagerScrollingState.value = true
    pagerPosState.floatValue = 1.45f
    composeRule.waitForIdle()

    pagerPosState.floatValue = 1.85f
    composeRule.waitForIdle()

    pagerPosState.floatValue = 2.0f
    isPagerScrollingState.value = false
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("nav_calls").assertIsDisplayed()
  }

  @Test
  fun `chat detail screen shows Edit action for recent own text message and updates inline composer`() {
    val now = System.currentTimeMillis()
    val myProfile = com.example.data.model.UserProfile(
      uid = "me",
      username = "me_user",
      displayName = "Me",
    )
    val chat = com.example.data.model.ChatThreadPreview(
      chatId = "me_partner",
      partnerUid = "partner",
      partnerUsername = "partner_user",
      partnerDisplayName = "Partner",
      partnerPublicKey = "pk_partner",
      status = com.example.data.model.ChatRequestStatus.ACCEPTED,
      initiatorUid = "me",
      blockedByMe = false,
      blockedByPartner = false,
      partnerTyping = false,
      unreadCount = 0,
      lastMessagePreview = "Partner hello",
      lastMessageSenderUid = "partner",
      lastMessageStatus = com.example.data.model.MessageStatus.READ,
      lastMessageTimeMs = now - 30_000L,
      mipStatus = com.example.data.model.MipStatus.NONE,
      mipSenderUid = "",
      mipNoteDecrypted = "",
      mipUpdatedTimeMs = 0L,
    )
    val editableMsg = com.example.data.model.ChatMessage(
      id = "msg_recent",
      chatId = "me_partner",
      senderUid = "me",
      recipientUid = "partner",
      content = com.example.data.model.MessageContent.Text("Original typo"),
      status = com.example.data.model.MessageStatus.SENT,
      timestampMs = now - 60_000L,
    )
    val partnerMsg = com.example.data.model.ChatMessage(
      id = "msg_partner",
      chatId = "me_partner",
      senderUid = "partner",
      recipientUid = "me",
      content = com.example.data.model.MessageContent.Text("Partner hello"),
      status = com.example.data.model.MessageStatus.READ,
      timestampMs = now - 30_000L,
      editedAtMs = now - 10_000L,
    )
    val messagesState = androidx.compose.runtime.mutableStateOf(listOf(editableMsg, partnerMsg))
    val editingState = androidx.compose.runtime.mutableStateOf<com.example.data.model.ChatMessage?>(null)
    var savedEditText: String? = null

    composeRule.setContent {
      com.example.ui.theme.MioTheme {
        com.example.ui.chats.ChatDetailScreen(
          myProfile = myProfile,
          chatState = com.example.data.model.UiState.Success(chat),
          messagesState = com.example.data.model.UiState.Success(messagesState.value),
          replyQuote = null,
          selectedMood = null,
          editingMessage = editingState.value,
          bannerNotice = null,
          onBack = {},
          onTextChanged = {},
          onSendMessage = { _, _ -> false },
          onRetryFailedMessage = { _, _ -> },
          onSetReplyQuote = { _, _ -> },
          onClearReplyQuote = {},
          onStartEditing = { msg -> editingState.value = msg },
          onCancelEditing = { editingState.value = null },
          onSaveEdit = { _, target, newText ->
            savedEditText = newText.trim()
            messagesState.value = messagesState.value.map {
              if (it.id == target.id) {
                it.copy(
                  content = com.example.data.model.MessageContent.Text(newText.trim()),
                  editedAtMs = System.currentTimeMillis(),
                )
              } else {
                it
              }
            }
            editingState.value = null
            true
          },
          onSelectMood = {},
          onToggleReaction = { _, _ -> },
          onDeleteForMe = {},
          onDeleteForEveryone = {},
          onClearChat = {},
          onRespondToChatInvite = {},
          onBlockPartner = {},
          onUnblockPartner = {},
          onReportPartner = { _, _, _ -> },
          onSendMipLetter = { _, _, _ -> },
          onRespondToMip = { _, _ -> },
          onDismissBanner = {},
          onRetry = {},
        )
      }
    }
    composeRule.waitForIdle()

    // Edited partner message displays Edited indicator in bubble
    composeRule.onNode(
      androidx.compose.ui.test.hasText(com.example.core.config.MioCopy.MESSAGE_EDITED_LABEL, substring = true)
    ).assertIsDisplayed()

    // Partner message action menu does NOT expose Edit and requires 0.7s hold
    composeRule.onNodeWithTag("message_bubble_msg_partner").performTouchInput {
      longClick(durationMillis = 750L)
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("message_context_menu_tray").assertIsDisplayed()
    composeRule.onNodeWithText("Reply").assertIsDisplayed()
    composeRule.onNodeWithTag("action_edit_message").assertDoesNotExist()
    composeRule.onNodeWithText("Reply").performClick()
    composeRule.waitForIdle()

    // Recent own message action menu exposes Edit Message
    composeRule.onNodeWithTag("message_bubble_msg_recent").performTouchInput {
      longClick(durationMillis = 750L)
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("action_edit_message").assertIsDisplayed().performClick()
    composeRule.waitForIdle()

    // Edit banner appears and composer is pre-filled
    composeRule.onNodeWithTag("edit_preview_bar").assertIsDisplayed()
    composeRule.onNodeWithTag("message_composer_input").performTextClearance()
    composeRule.onNodeWithTag("message_composer_input").performTextInput("Corrected text")
    composeRule.onNodeWithTag("send_message_button").performClick()
    composeRule.waitForIdle()

    assertEquals("Corrected text", savedEditText)
    composeRule.onNodeWithTag("edit_preview_bar").assertDoesNotExist()
    composeRule.onNodeWithText("Corrected text").assertIsDisplayed()
  }

  @Test
  fun chatDetailScreen_floatingLiquidGlassContextMenu_supports07sHoldMoreFeaturesAndDragHandle() {
    val now = System.currentTimeMillis()
    val myProfile = com.example.data.model.UserProfile(
      id = "me",
      uid = "me",
      username = "me_user",
      displayName = "Me",
      publicKey = "pk_me",
      ageConfirmed = true,
    )
    val chat = com.example.data.model.ChatThreadPreview(
      chatId = "c_menu",
      partnerUid = "partner",
      partnerUsername = "partner_user",
      partnerDisplayName = "Partner",
      partnerPublicKey = "pk_partner",
      status = com.example.data.model.ChatRequestStatus.ACCEPTED,
      initiatorUid = "me",
      blockedByMe = false,
      blockedByPartner = false,
      partnerTyping = false,
      unreadCount = 0,
      lastMessagePreview = "Hold me",
      lastMessageSenderUid = "me",
      lastMessageStatus = com.example.data.model.MessageStatus.DELIVERED,
      lastMessageTimeMs = now,
      mipStatus = com.example.data.model.MipStatus.NONE,
      mipSenderUid = "",
      mipNoteDecrypted = "",
      mipUpdatedTimeMs = 0L,
    )
    val partnerMsg = com.example.data.model.ChatMessage(
      id = "msg_partner_menu",
      chatId = "c_menu",
      senderUid = "partner",
      recipientUid = "me",
      content = com.example.data.model.MessageContent.Text("Partner message"),
      status = com.example.data.model.MessageStatus.DELIVERED,
      timestampMs = now - 60_000L,
    )
    val ownMsg2 = com.example.data.model.ChatMessage(
      id = "msg_own_menu_2",
      chatId = "c_menu",
      senderUid = "me",
      recipientUid = "partner",
      content = com.example.data.model.MessageContent.Text("Second own message"),
      status = com.example.data.model.MessageStatus.DELIVERED,
      timestampMs = now - 45_000L,
    )
    val ownMsg = com.example.data.model.ChatMessage(
      id = "msg_own_menu",
      chatId = "c_menu",
      senderUid = "me",
      recipientUid = "partner",
      content = com.example.data.model.MessageContent.Text("Liquid glass check"),
      status = com.example.data.model.MessageStatus.DELIVERED,
      timestampMs = now - 30_000L,
    )
    val deletedForMeIds = mutableListOf<String>()
    val deletedForEveryoneIds = mutableListOf<String>()
    var replyTriggered = false

    composeRule.setContent {
      com.example.ui.theme.MioTheme {
        com.example.ui.chats.ChatDetailScreen(
          myProfile = myProfile,
          chatState = com.example.data.model.UiState.Success(chat),
          messagesState = com.example.data.model.UiState.Success(listOf(partnerMsg, ownMsg2, ownMsg)),
          replyQuote = null,
          selectedMood = null,
          editingMessage = null,
          bannerNotice = null,
          onBack = {},
          onTextChanged = {},
          onSendMessage = { _, _ -> false },
          onRetryFailedMessage = { _, _ -> },
          onSetReplyQuote = { _, _ -> replyTriggered = true },
          onClearReplyQuote = {},
          onSelectMood = {},
          onToggleReaction = { _, _ -> },
          onDeleteForMe = { deletedForMeIds.add(it) },
          onDeleteForEveryone = { deletedForEveryoneIds.add(it) },
          onClearChat = {},
          onRespondToChatInvite = {},
          onBlockPartner = {},
          onUnblockPartner = {},
          onReportPartner = { _, _, _ -> },
          onSendMipLetter = { _, _, _ -> },
          onRespondToMip = { _, _ -> },
          onDismissBanner = {},
          onRetry = {},
        )
      }
    }
    composeRule.waitForIdle()

    // Holding less than 0.7s (e.g., 450ms) must NOT trigger the context menu
    composeRule.onNodeWithTag("message_bubble_msg_own_menu").performTouchInput {
      down(center)
      advanceEventTime(450L)
      up()
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("message_context_menu_tray").assertDoesNotExist()

    // Holding for 0.7s triggers the floating glass tray with rearranged primary actions
    composeRule.onNodeWithTag("message_bubble_msg_own_menu").performTouchInput {
      longClick(durationMillis = 750L)
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("message_context_menu_tray").assertIsDisplayed()
    composeRule.onNodeWithTag("reaction_pick_❤️").assertDoesNotExist()
    composeRule.onNodeWithTag("context_menu_action_reply").assertIsDisplayed()
    composeRule.onNodeWithTag("action_edit_message").assertIsDisplayed()
    composeRule.onNodeWithTag("context_menu_action_copy").assertIsDisplayed()
    composeRule.onNodeWithTag("context_menu_action_delete_me").assertIsDisplayed()
    composeRule.onNodeWithTag("context_menu_action_delete_everyone").assertIsDisplayed()
    composeRule.onNodeWithTag("context_menu_more_features").assertIsDisplayed()

    // Select & Report start behind " More "
    composeRule.onNodeWithTag("context_menu_action_select").assertDoesNotExist()
    composeRule.onNodeWithTag("context_menu_action_report").assertDoesNotExist()

    // Dragging the "..." handle moves the floating tray
    val beforeDragBounds = composeRule.onNodeWithTag("message_context_menu_tray").getBoundsInRoot()
    composeRule.onNodeWithTag("context_menu_drag_handle").performTouchInput {
      down(center)
      advanceEventTime(40L)
      moveBy(androidx.compose.ui.geometry.Offset(-30f, 0f))
      advanceEventTime(40L)
      moveBy(androidx.compose.ui.geometry.Offset(-60f, 0f))
      advanceEventTime(40L)
      up()
    }
    composeRule.waitForIdle()
    val afterDragBounds = composeRule.onNodeWithTag("message_context_menu_tray").getBoundsInRoot()
    assertTrue(afterDragBounds.left < beforeDragBounds.left)

    // Opening " More " shows layered secondary card with Select + Report and NO Back button
    composeRule.onNodeWithTag("context_menu_more_features").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("message_context_menu_more_tray").assertIsDisplayed()
    composeRule.onNodeWithTag("context_menu_action_select").assertIsDisplayed()
    composeRule.onNodeWithTag("context_menu_action_report").assertIsDisplayed()
    composeRule.onNodeWithTag("context_menu_collapse_more").assertDoesNotExist()

    // Tapping the peeking previous floating bar switches back to primary without triggering Reply/etc.
    composeRule.onNodeWithTag("context_menu_switch_to_primary").performClick()
    composeRule.waitForIdle()
    assertTrue(!replyTriggered)
    composeRule.onNodeWithTag("message_context_menu_more_tray").assertDoesNotExist()
    composeRule.onNodeWithTag("message_context_menu_tray").assertIsDisplayed()

    // Re-open " More " and tap outside scrim -> closes the entire floating option bar immediately
    composeRule.onNodeWithTag("context_menu_more_features").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("message_context_menu_more_tray").assertIsDisplayed()
    composeRule.onNodeWithTag("context_menu_scrim").performTouchInput {
      down(androidx.compose.ui.geometry.Offset(10f, 10f))
      advanceEventTime(20L)
      up()
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("message_context_menu_tray").assertDoesNotExist()
    composeRule.onNodeWithTag("message_context_menu_more_tray").assertDoesNotExist()

    // Re-open menu, open " More ", click "Select" -> enters multi-message selection mode
    composeRule.onNodeWithTag("message_bubble_msg_own_menu").performTouchInput {
      longClick(durationMillis = 750L)
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("context_menu_more_features").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("context_menu_action_select").performClick()
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("selection_top_bar").assertIsDisplayed()
    composeRule.onNodeWithText("1 selected").assertIsDisplayed()

    // Select second own message -> still own-only, so Delete for everyone is offered
    composeRule.onNodeWithTag("message_select_row_msg_own_menu_2").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText("2 selected").assertIsDisplayed()
    composeRule.onNodeWithTag("selection_delete_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("selection_confirm_delete_everyone").assertIsDisplayed()
    composeRule.onNodeWithTag("selection_confirm_delete_me").assertIsDisplayed()
    composeRule.onNodeWithTag("selection_confirm_cancel").performClick()
    composeRule.waitForIdle()

    // Also select partner's message -> mixed selection only allows Delete for me (like WhatsApp)
    composeRule.onNodeWithTag("message_select_row_msg_partner_menu").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText("3 selected").assertIsDisplayed()
    composeRule.onNodeWithTag("selection_delete_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("selection_confirm_delete_everyone").assertDoesNotExist()
    composeRule.onNodeWithTag("selection_confirm_delete_me").assertIsDisplayed().performClick()
    composeRule.waitForIdle()

    assertEquals(listOf("msg_partner_menu", "msg_own_menu_2", "msg_own_menu"), deletedForMeIds)
    assertTrue(deletedForEveryoneIds.isEmpty())
    composeRule.onNodeWithTag("selection_top_bar").assertDoesNotExist()
  }

  @Test
  fun chatDetailScreen_doubleTapReactionPill_expandsTraySearchesAndEditsFavorites() {
    val now = System.currentTimeMillis()
    val myProfile = com.example.data.model.UserProfile(
      id = "me",
      uid = "me",
      username = "me_user",
      displayName = "Me",
      publicKey = "pk_me",
      ageConfirmed = true,
    )
    val chat = com.example.data.model.ChatThreadPreview(
      chatId = "c_react",
      partnerUid = "partner",
      partnerUsername = "partner_user",
      partnerDisplayName = "Partner",
      partnerPublicKey = "pk_partner",
      status = com.example.data.model.ChatRequestStatus.ACCEPTED,
      initiatorUid = "me",
      blockedByMe = false,
      blockedByPartner = false,
      partnerTyping = false,
      unreadCount = 0,
      lastMessagePreview = "Double tap me",
      lastMessageSenderUid = "partner",
      lastMessageStatus = com.example.data.model.MessageStatus.DELIVERED,
      lastMessageTimeMs = now,
      mipStatus = com.example.data.model.MipStatus.NONE,
      mipSenderUid = "",
      mipNoteDecrypted = "",
      mipUpdatedTimeMs = 0L,
    )
    val targetMsg = com.example.data.model.ChatMessage(
      id = "msg_react_1",
      chatId = "c_react",
      senderUid = "partner",
      recipientUid = "me",
      content = com.example.data.model.MessageContent.Text("Double tap me"),
      status = com.example.data.model.MessageStatus.DELIVERED,
      timestampMs = now - 20_000L,
    )
    var reactedEmoji: Pair<String, String>? = null
    var savedFavorites: List<String>? = null

    composeRule.setContent {
      com.example.ui.theme.MioTheme {
        com.example.ui.chats.ChatDetailScreen(
          myProfile = myProfile,
          chatState = com.example.data.model.UiState.Success(chat),
          messagesState = com.example.data.model.UiState.Success(listOf(targetMsg)),
          replyQuote = null,
          selectedMood = null,
          editingMessage = null,
          bannerNotice = null,
          onBack = {},
          onTextChanged = {},
          onSendMessage = { _, _ -> false },
          onRetryFailedMessage = { _, _ -> },
          onSetReplyQuote = { _, _ -> },
          onClearReplyQuote = {},
          onSelectMood = {},
          onToggleReaction = { msgId, emoji -> reactedEmoji = msgId to emoji },
          onUpdateFavoriteReactionEmojis = { savedFavorites = it },
          onDeleteForMe = {},
          onDeleteForEveryone = {},
          onClearChat = {},
          onRespondToChatInvite = {},
          onBlockPartner = {},
          onUnblockPartner = {},
          onReportPartner = { _, _, _ -> },
          onSendMipLetter = { _, _, _ -> },
          onRespondToMip = { _, _ -> },
          onDismissBanner = {},
          onRetry = {},
        )
      }
    }
    composeRule.waitForIdle()

    // Double-tap bubble opens the 6-emoji reaction pill with '+' action button
    composeRule.onNodeWithTag("message_bubble_msg_react_1").performTouchInput {
      down(center)
      advanceEventTime(20L)
      up()
      advanceEventTime(60L)
      down(center)
      advanceEventTime(20L)
      up()
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("reaction_pill_tray").assertIsDisplayed()
    composeRule.onNodeWithTag("reaction_pill_emoji_0").assertIsDisplayed()
    composeRule.onNodeWithTag("reaction_pill_emoji_5").assertIsDisplayed()
    composeRule.onNodeWithTag("reaction_pill_action_button").assertIsDisplayed()
    composeRule.onNodeWithTag("expanded_emoji_tray").assertDoesNotExist()

    // Clicking '+' expands the floating system emoji tray with search bar & bottom categories,
    // and transforms '+' into Pencil button
    composeRule.onNodeWithTag("reaction_pill_action_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("expanded_emoji_tray").assertIsDisplayed()
    composeRule.onNodeWithTag("emoji_search_input").assertIsDisplayed()
    composeRule.onNodeWithTag("emoji_category_bar").assertIsDisplayed()
    composeRule.onNodeWithTag("emoji_category_ANIMALS").assertIsDisplayed()

    // Click Pencil button -> enters favorite edit mode, pick slot 1 ("😂"), search "fire", select "🔥"
    composeRule.onNodeWithTag("reaction_pill_action_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("emoji_edit_hint_text").assertIsDisplayed()
    composeRule.onNodeWithTag("reaction_pill_emoji_1").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("emoji_search_input").performTextInput("fire")
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("emoji_grid_item_🔥").assertIsDisplayed().performClick()
    composeRule.waitForIdle()

    assertEquals(listOf("❤️", "🔥", "😮", "😢", "🙏", "👍"), savedFavorites)
    // Editing favorites did NOT accidentally react on the message
    assertEquals(null, reactedEmoji)

    // Exit edit mode by clicking Pencil again, clear search via category tap, and react directly from tray
    composeRule.onNodeWithTag("reaction_pill_action_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("emoji_category_FOOD").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("emoji_search_input").performTextInput("pizza")
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("emoji_grid_item_🍕").assertIsDisplayed().performClick()
    composeRule.waitForIdle()

    assertEquals("msg_react_1" to "🍕", reactedEmoji)
    composeRule.onNodeWithTag("reaction_pill_tray").assertDoesNotExist()
  }
}
