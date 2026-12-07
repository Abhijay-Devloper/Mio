package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Build
import com.example.core.config.CatMood
import com.example.core.crypto.DeviceKeyProtector
import com.example.core.crypto.EcdhAesCryptoService
import com.example.core.feedback.MoodFeedbackManager
import com.example.core.media.WebpImageCompressor
import com.example.data.remote.MeteredIceServerProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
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
      override suspend fun markChatAsRead(chatId: String, myUid: String, unreadMessageIds: List<String>, updateLastMessagePreviewStatus: Boolean) = Unit
      override suspend fun syncOutgoingReceiptStatus(chatId: String, myUid: String, lastMessageStatus: com.example.data.model.MessageStatus?, lastMessageTimeMs: Long) = Unit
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
      )
      .allowMainThreadQueries()
      .build()

    try {
      val existing = migratedDb.localMessageDao().getById("legacy_1", "u1")
      assertEquals("Hello from v1", existing?.textBody)
      assertEquals(null, existing?.replyStoryId)
      assertEquals(null, existing?.replyStoryImageUrl)
    } finally {
      migratedDb.close()
      dbFile.delete()
    }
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
}
