package com.example.data.remote

import android.util.Log
import com.example.core.config.MioConstants
import com.example.data.model.OwnerStoryGroup
import com.example.data.model.StoryDoc
import com.example.data.model.StoryItem
import com.example.data.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.io.File
import java.util.Date

interface StoriesService {
  suspend fun fetchActiveStoriesForOwners(ownerUids: List<String>, myUid: String): Result<List<OwnerStoryGroup>>
  suspend fun createStoryFromFile(
    profile: UserProfile,
    storyId: String,
    file: File,
    fileName: String,
    mimeType: String,
  ): Result<StoryItem>
  suspend fun toggleLike(storyId: String, myUid: String): Result<List<String>>
  suspend fun deleteStory(story: StoryItem, myUid: String): Result<Unit>
}

class FirebaseStoriesRepository(
  private val db: FirebaseFirestore,
  private val cleanupHelper: StoryCleanupHelper,
  private val imageUploader: ImageUploadService = CloudinaryImageUploader(),
  private val auth: FirebaseAuth = Firebase.auth,
) : StoriesService {

  private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  private fun requireUserId(): String {
    return auth.currentUser?.uid
      ?: throw IllegalStateException("User must be signed in with Google.")
  }

  override suspend fun fetchActiveStoriesForOwners(
    ownerUids: List<String>,
    myUid: String,
  ): Result<List<OwnerStoryGroup>> {
    return try {
      requireUserId()
      val safeOwners = ownerUids
        .filter { it.isNotBlank() && MioConstants.SAFE_ID_REGEX.matches(it) }
        .distinct()
      if (safeOwners.isEmpty()) {
        return Result.success(emptyList())
      }

      val nowMs = System.currentTimeMillis()
      val expiredQueue = mutableListOf<StoryItem>()

      val perOwnerResults = coroutineScope {
        safeOwners.map { ownerUid ->
          async {
            runCatching {
              val snap = db.collection("stories")
                .whereEqualTo("ownerUid", ownerUid)
                .limit(MioConstants.STORIES_QUERY_LIMIT)
                .get()
                .await()
              snap.toObjects(
                StoryDoc::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
              ).mapNotNull { doc -> docToStoryItem(doc) }
            }.onFailure { err ->
              val root = unwrapFirestoreError(err)
              if (root is FirebaseFirestoreException && root.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                Log.d(TAG, "Story read skipped by privacy rules for $ownerUid")
              } else {
                Log.w(TAG, "Story fetch error for $ownerUid: ${err.javaClass.simpleName}")
              }
            }.getOrDefault(emptyList())
          }
        }.awaitAll()
      }

      val activeByOwner = linkedMapOf<String, MutableList<StoryItem>>()
      for (items in perOwnerResults) {
        for (item in items) {
          if (item.isExpired(nowMs)) {
            expiredQueue.add(item)
          } else {
            activeByOwner.getOrPut(item.ownerUid) { mutableListOf() }.add(item)
          }
        }
      }

      // Immediately erase expired stories from both Cloud Firestore and Cloudinary
      if (expiredQueue.isNotEmpty()) {
        cleanupScope.launch {
          for (expired in expiredQueue) {
            cleanupHelper.eraseStoryCompletely(
              storyId = expired.id,
              cloudinaryPublicId = expired.cloudinaryPublicId,
              isOwner = expired.ownerUid == myUid,
            )
          }
        }
      }

      val groups = activeByOwner.values.mapNotNull { list ->
        if (list.isEmpty()) return@mapNotNull null
        val sorted = list.sortedBy { it.createdAtMs }
        val latest = sorted.last()
        OwnerStoryGroup(
          ownerUid = latest.ownerUid,
          ownerUsername = latest.ownerUsername,
          ownerDisplayName = latest.ownerDisplayName,
          ownerAvatarUrl = latest.ownerAvatarUrl,
          stories = sorted,
        )
      }.sortedWith(
        compareByDescending<OwnerStoryGroup> { it.ownerUid == myUid }
          .thenByDescending { it.latestStory.createdAtMs }
      )

      Result.success(groups)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.LIST, "stories")
      Result.failure(e)
    }
  }

  override suspend fun createStoryFromFile(
    profile: UserProfile,
    storyId: String,
    file: File,
    fileName: String,
    mimeType: String,
  ): Result<StoryItem> {
    val path = "stories/$storyId"
    return try {
      val signedInUid = requireUserId()
      check(signedInUid == profile.uid) { "Signed-in user mismatch." }
      require(MioConstants.SAFE_ID_REGEX.matches(storyId)) { "Invalid story identifier." }

      val uploadResult = imageUploader.uploadImageFileWithMetadata(
        file = file,
        fileName = fileName,
        mimeType = mimeType,
      ).getOrThrow()

      val nowMs = System.currentTimeMillis()
      val expiresAtMs = nowMs + MioConstants.STORY_DURATION_MS
      val cleanUsername = profile.username.lowercase().ifBlank { "user" }
      val cleanDisplay = profile.displayName.trim().ifBlank { cleanUsername }
        .take(MioConstants.MAX_DISPLAY_NAME_LENGTH)
      val cleanAvatarUrl = profile.resolvedAvatarUrl().trim().take(MAX_URL_LENGTH)

      val payload = buildMap<String, Any> {
        put("ownerUid", profile.uid)
        put("ownerUsername", cleanUsername)
        put("ownerDisplayName", cleanDisplay)
        if (cleanAvatarUrl.isNotBlank()) {
          put("ownerAvatarUrl", cleanAvatarUrl)
        }
        put("imageUrl", uploadResult.secureUrl.take(MAX_URL_LENGTH))
        put("cloudinaryPublicId", uploadResult.publicId)
        put("likes", emptyList<String>())
        put("createdAt", FieldValue.serverTimestamp())
        put("expiresAt", Timestamp(Date(expiresAtMs)))
        put("updatedAt", FieldValue.serverTimestamp())
      }

      db.collection("stories").document(storyId).set(payload).await()

      Result.success(
        StoryItem(
          id = storyId,
          ownerUid = profile.uid,
          ownerUsername = cleanUsername,
          ownerDisplayName = cleanDisplay,
          ownerAvatarUrl = cleanAvatarUrl,
          imageUrl = uploadResult.secureUrl.take(MAX_URL_LENGTH),
          cloudinaryPublicId = uploadResult.publicId,
          likes = emptyList(),
          createdAtMs = nowMs,
          expiresAtMs = expiresAtMs,
        )
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  override suspend fun toggleLike(storyId: String, myUid: String): Result<List<String>> {
    val path = "stories/$storyId"
    return try {
      val signedInUid = requireUserId()
      check(signedInUid == myUid) { "Signed-in user mismatch." }
      require(MioConstants.SAFE_ID_REGEX.matches(storyId)) { "Invalid story identifier." }

      val docRef = db.collection("stories").document(storyId)
      val updatedLikes = db.runTransaction { tx ->
        val snap = tx.get(docRef)
        if (!snap.exists()) {
          throw IllegalStateException("This story is no longer available.")
        }
        val expiresAt = snap.getTimestamp("expiresAt")?.toDate()?.time ?: 0L
        if (expiresAt <= System.currentTimeMillis()) {
          throw IllegalStateException("This story has expired.")
        }
        val currentLikes = (snap.get("likes") as? List<*>)
          ?.filterIsInstance<String>()
          ?.distinct()
          .orEmpty()
        val nextLikes = if (myUid in currentLikes) {
          currentLikes.filter { it != myUid }
        } else {
          if (currentLikes.size >= MioConstants.MAX_STORY_LIKES) {
            currentLikes
          } else {
            currentLikes + myUid
          }
        }
        tx.update(
          docRef,
          mapOf(
            "likes" to nextLikes,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        nextLikes
      }.await()

      Result.success(updatedLikes)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  override suspend fun deleteStory(story: StoryItem, myUid: String): Result<Unit> {
    return cleanupHelper.eraseStoryCompletely(
      storyId = story.id,
      cloudinaryPublicId = story.cloudinaryPublicId,
      isOwner = story.ownerUid == myUid,
    )
  }

  private fun docToStoryItem(doc: StoryDoc): StoryItem? {
    if (doc.id.isBlank() || doc.ownerUid.isBlank() || doc.imageUrl.isBlank()) return null
    val createdMs = doc.createdAt?.toDate()?.time ?: System.currentTimeMillis()
    val expiresMs = doc.expiresAt?.toDate()?.time ?: (createdMs + MioConstants.STORY_DURATION_MS)
    return StoryItem(
      id = doc.id,
      ownerUid = doc.ownerUid,
      ownerUsername = doc.ownerUsername,
      ownerDisplayName = doc.ownerDisplayName,
      ownerAvatarUrl = doc.ownerAvatarUrl,
      imageUrl = doc.imageUrl,
      cloudinaryPublicId = doc.cloudinaryPublicId,
      likes = doc.likes.distinct(),
      createdAtMs = createdMs,
      expiresAtMs = expiresMs,
    )
  }

  private companion object {
    const val TAG = "StoriesRepo"
    const val MAX_URL_LENGTH = 1024
  }
}
