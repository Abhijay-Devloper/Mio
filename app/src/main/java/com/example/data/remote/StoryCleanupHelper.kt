package com.example.data.remote

import android.util.Log
import com.example.core.config.MioConstants
import com.example.core.notifications.OkHttpPushNotificationRelay
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Handles complete story erasure across both Cloud Firestore (`stories/{storyId}`)
 * and Cloudinary via the Vercel `<VERCEL_BASE_URL>/api/delete-story` endpoint.
 *
 * Security invariant: CLOUDINARY_API_SECRET never lives in the Android client;
 * Cloudinary destruction is always authenticated and signed server-side on Vercel.
 */
class StoryCleanupHelper(
  private val db: FirebaseFirestore,
  private val auth: FirebaseAuth = Firebase.auth,
  private val httpClient: OkHttpClient = defaultClient(),
  private val deleteEndpointUrl: String? = resolveDeleteStoryUrl(),
) {
  private val inFlightDeletions = ConcurrentHashMap.newKeySet<String>()

  suspend fun eraseStoryCompletely(
    storyId: String,
    cloudinaryPublicId: String,
    isOwner: Boolean,
  ): Result<Unit> {
    if (!MioConstants.SAFE_ID_REGEX.matches(storyId)) {
      return Result.failure(IllegalArgumentException("Invalid story identifier."))
    }
    if (!inFlightDeletions.add(storyId)) {
      return Result.success(Unit)
    }
    return try {
      // 1. Delete Firestore document (and its views subcollection) immediately when the caller owns it
      var firestoreErr: Throwable? = null
      if (isOwner) {
        try {
          val storyRef = db.collection("stories").document(storyId)
          val viewsSnap = runCatching {
            storyRef.collection("views").limit(MioConstants.MAX_STORY_VIEWS_QUERY).get().await()
          }.getOrNull()
          if (viewsSnap != null && !viewsSnap.isEmpty) {
            val batch = db.batch()
            viewsSnap.documents.forEach { batch.delete(it.reference) }
            runCatching { batch.commit().await() }
          }
          storyRef.delete().await()
        } catch (e: CancellationException) {
          throw e
        } catch (t: Throwable) {
          firestoreErr = t
          Log.w(TAG, "Firestore story delete failed for $storyId: ${t.javaClass.simpleName}")
        }
      }

      // 2. Call Vercel /api/delete-story so Cloudinary asset (and any expired friend doc) is erased server-side
      val endpoint = deleteEndpointUrl
      if (!endpoint.isNullOrBlank() && cloudinaryPublicId.isNotBlank()) {
        val token = runCatching {
          auth.currentUser?.getIdToken(false)?.await()?.token
        }.getOrNull()?.takeIf { it.isNotBlank() }
        if (!token.isNullOrBlank()) {
          val backendResult = postDeleteStory(
            url = endpoint,
            idToken = token,
            storyId = storyId,
            cloudinaryPublicId = cloudinaryPublicId,
          )
          if (backendResult.isFailure && firestoreErr != null) {
            return Result.failure(firestoreErr)
          }
          if (backendResult.isFailure && !isOwner) {
            return backendResult
          }
        }
      }

      if (firestoreErr != null) {
        Result.failure(firestoreErr)
      } else {
        Result.success(Unit)
      }
    } finally {
      inFlightDeletions.remove(storyId)
    }
  }

  private suspend fun postDeleteStory(
    url: String,
    idToken: String,
    storyId: String,
    cloudinaryPublicId: String,
  ): Result<Unit> = withContext(Dispatchers.IO) {
    try {
      val payload = JSONObject().apply {
        put("storyId", storyId)
        put("cloudinaryPublicId", cloudinaryPublicId)
      }.toString().toRequestBody(JSON_MEDIA_TYPE)

      val request = Request.Builder()
        .url(url)
        .header("Authorization", "Bearer $idToken")
        .header("Content-Type", "application/json")
        .post(payload)
        .build()

      httpClient.newCall(request).execute().use { response ->
        if (response.isSuccessful) {
          Result.success(Unit)
        } else {
          Log.w(TAG, "Vercel delete-story returned HTTP ${response.code}")
          Result.failure(IllegalStateException("HTTP ${response.code}"))
        }
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w(TAG, "Vercel delete-story failed: ${e.javaClass.simpleName}")
      Result.failure(e)
    }
  }

  companion object {
    private const val TAG = "StoryCleanupHelper"
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    private fun defaultClient(): OkHttpClient {
      return OkHttpClient.Builder()
        .connectTimeout(MioConstants.STORY_DELETE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .readTimeout(MioConstants.STORY_DELETE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .writeTimeout(MioConstants.STORY_DELETE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .build()
    }

    fun resolveDeleteStoryUrl(): String? {
      val notifyUrl = OkHttpPushNotificationRelay.resolveEndpointUrl() ?: return null
      return notifyUrl.removeSuffix("/api/notify") + "/api/delete-story"
    }
  }
}
