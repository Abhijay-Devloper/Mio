package com.example

import android.Manifest
import android.app.Application
import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.core.calls.CallActionReceiver
import com.example.core.calls.MioCallForegroundService
import com.example.core.config.CatMood
import com.example.core.config.FirebaseAppGuard
import com.example.core.crypto.DeviceKeyProtector
import com.example.core.crypto.EcdhAesCryptoService
import com.example.core.feedback.MoodFeedbackManager
import com.example.core.media.WebpImageCompressor
import com.example.data.model.OwnerStoryGroup
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.security.GeneralSecurityException
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CrashFixRegressionTest {

  private class RebootInvalidatingProtector : DeviceKeyProtector {
    var simulateKeystoreWipedAfterReboot = false
    private val keys = mutableMapOf<String, ByteArray>()

    override fun wrap(alias: String, plainKeyBytes: ByteArray): String {
      keys.putIfAbsent(alias, plainKeyBytes.copyOf())
      val masked = ByteArray(plainKeyBytes.size) { idx ->
        (plainKeyBytes[idx].toInt() xor 0x33).toByte()
      }
      return "ak2:testiv:${Base64.getEncoder().encodeToString(masked)}"
    }

    override fun unwrap(alias: String, wrappedPayload: String): ByteArray {
      if (simulateKeystoreWipedAfterReboot) {
        throw GeneralSecurityException("Keystore key invalidated after reboot")
      }
      val b64 = wrappedPayload.substringAfter("ak2:testiv:")
      val masked = Base64.getDecoder().decode(b64)
      return ByteArray(masked.size) { idx ->
        (masked[idx].toInt() xor 0x33).toByte()
      }
    }

    override fun deleteKey(alias: String) {
      keys.remove(alias)
    }
  }

  @Test
  fun `firebase guard and firestore error handler never throw when firebase uninitialized`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    // Guarded entry points must never throw uncaught IllegalStateException even if uninitialized
    FirebaseAppGuard.ensureInitialized(app)
    FirebaseAppGuard.safeAuthOrNull(app)
    FirebaseAppGuard.safeFirestoreOrNull(app)
    val errorJson = handleFirestoreError(
      exception = IllegalStateException("Test transient failure"),
      operationType = OperationType.GET,
      path = "chats/test_chat",
    )
    assertTrue(errorJson.contains("IllegalStateException"))
  }

  @Test
  fun `ecdh keystore recovery regenerates clean keypair when wrapped key fails after reboot`() = runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val protector = RebootInvalidatingProtector()
    val crypto = EcdhAesCryptoService(app, protector)

    val uid = "reboot_recovery_uid_${System.nanoTime()}"
    val firstPub = crypto.ensureKeyPair(uid)
    assertTrue(firstPub.isNotBlank())

    // Simulate OS reboot invalidating keystore key; then next boot recovers with a fresh usable keypair
    protector.simulateKeystoreWipedAfterReboot = true
    protector.deleteKey("mio_ecdh_wrap_$uid")
    // Allow re-wrap to succeed once invalidated stale entry is cleared
    val recoveringProtector = object : DeviceKeyProtector {
      private var failNextUnwrap = true
      override fun wrap(alias: String, plainKeyBytes: ByteArray): String {
        return protector.apply { simulateKeystoreWipedAfterReboot = false }.wrap(alias, plainKeyBytes)
      }

      override fun unwrap(alias: String, wrappedPayload: String): ByteArray {
        if (failNextUnwrap) {
          failNextUnwrap = false
          throw GeneralSecurityException("Simulated KeyPermanentlyInvalidatedException")
        }
        return protector.unwrap(alias, wrappedPayload)
      }

      override fun deleteKey(alias: String) = protector.deleteKey(alias)
    }

    val recoveredService = EcdhAesCryptoService(app, recoveringProtector)
    val regeneratedPub = recoveredService.ensureKeyPair(uid)
    assertTrue(regeneratedPub.isNotBlank())
    assertNotEquals(firstPub, regeneratedPub)

    try {
      val encrypted = recoveredService.encrypt("Still alive", regeneratedPub, uid)
      val decrypted = recoveredService.decrypt(
        ciphertextBase64 = encrypted.ciphertext,
        nonceBase64 = encrypted.nonce,
        peerPublicKeyBase64 = regeneratedPub,
        myUid = uid,
      )
      assertEquals("Still alive", decrypted)
    } finally {
      recoveredService.clearKeys(uid)
    }
  }

  @Test
  fun `decodeSampledFile downsamples oversized images and safely handles empty, missing, or corrupt files`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val dir = File(app.cacheDir, "crash_fix_test_images").apply { mkdirs() }
    val validFile = File(dir, "large.png")
    val emptyFile = File(dir, "empty.webp").apply { writeBytes(byteArrayOf()) }
    val corruptFile = File(dir, "corrupt.jpg").apply {
      writeBytes(byteArrayOf(0x01, 0x02, 0x03, 0x04))
    }
    val missingFile = File(dir, "does_not_exist.png")

    val source = Bitmap.createBitmap(1600, 1200, Bitmap.Config.ARGB_8888).apply {
      eraseColor(Color.MAGENTA)
    }
    FileOutputStream(validFile).use { out ->
      source.compress(Bitmap.CompressFormat.PNG, 100, out)
    }
    source.recycle()

    val sampled = WebpImageCompressor.decodeSampledFile(validFile.absolutePath, maxEdgePx = 400)
    assertNotNull(sampled)
    assertTrue((sampled?.width ?: Int.MAX_VALUE) <= 400)
    assertTrue((sampled?.height ?: Int.MAX_VALUE) <= 400)
    sampled?.recycle()

    // Corrupt bytes must never throw (real Android returns null; Robolectric shadow may return bounded bitmap)
    val corruptDecoded = WebpImageCompressor.decodeSampledFile(corruptFile.absolutePath, maxEdgePx = 400)
    corruptDecoded?.let { bmp ->
      assertTrue(bmp.width <= 400 && bmp.height <= 400)
      bmp.recycle()
    }
    assertNull(WebpImageCompressor.decodeSampledFile(emptyFile.absolutePath, maxEdgePx = 400))
    assertNull(WebpImageCompressor.decodeSampledFile(missingFile.absolutePath, maxEdgePx = 400))
    assertNull(WebpImageCompressor.decodeSampledFile(null, maxEdgePx = 400))
    assertNull(WebpImageCompressor.decodeSampledFile(validFile.absolutePath, maxEdgePx = 0))
  }

  @Test
  fun `call foreground service survives sticky null restart and missing permissions without crashing`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    Shadows.shadowOf(app).denyPermissions(
      Manifest.permission.RECORD_AUDIO,
      Manifest.permission.CAMERA,
      Manifest.permission.MANAGE_OWN_CALLS,
    )

    val controller = Robolectric.buildService(MioCallForegroundService::class.java).create()
    val service = controller.get()

    val nullIntentResult = service.onStartCommand(null, 0, 1)
    assertEquals(Service.START_NOT_STICKY, nullIntentResult)

    val startWithoutPermIntent = Intent(app, MioCallForegroundService::class.java).apply {
      action = MioCallForegroundService.ACTION_START_OR_UPDATE
      putExtra(MioCallForegroundService.EXTRA_PEER_NAME, "Maya")
      putExtra(MioCallForegroundService.EXTRA_IS_VIDEO, false)
    }
    val deniedStartResult = service.onStartCommand(startWithoutPermIntent, 0, 2)
    assertEquals(Service.START_NOT_STICKY, deniedStartResult)

    val endCallIntent = Intent(app, MioCallForegroundService::class.java).apply {
      action = MioCallForegroundService.ACTION_END_CALL
    }
    val endResult = service.onStartCommand(endCallIntent, 0, 3)
    assertEquals(Service.START_NOT_STICKY, endResult)

    // Companion helper should skip FGS start gracefully when permissions are missing
    MioCallForegroundService.startOrUpdate(app, peerName = "Maya", isVideo = false)
    controller.destroy()
  }

  @Test
  fun `call action receiver handles missing extras and hangup cleanly`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val receiver = CallActionReceiver()

    receiver.onReceive(
      app,
      Intent(app, CallActionReceiver::class.java).apply {
        action = CallActionReceiver.ACTION_DECLINE_CALL
      },
    )
    receiver.onReceive(app, CallActionReceiver.hangUpIntent(app))
  }

  @Test
  fun `mood feedback manager gracefully handles missing audio files without crashing`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val manager = MoodFeedbackManager(app)
    CatMood.entries.forEach { mood ->
      manager.triggerMoodFeedback(mood = mood, hapticsEnabled = true, soundsEnabled = true)
    }
    manager.playLightTick()
  }

  @Test
  fun `empty owner story group returns null latestStory instead of throwing`() {
    val emptyGroup = OwnerStoryGroup(
      ownerUid = "owner_empty",
      ownerUsername = "empty_user",
      ownerDisplayName = "Empty User",
      stories = emptyList(),
    )
    assertNull(emptyGroup.latestStory)
  }
}
