package com.example.data.remote

import android.util.Log
import com.example.core.config.MioConstants
import com.example.data.model.OwnerStoryGroup
import com.example.data.model.PublicProfileDoc
import com.example.data.model.StoryDoc
import com.example.data.model.StoryItem
import com.example.data.model.StoryViewDoc
import com.example.data.model.StoryViewRecord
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
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.io.File
import java.util.Date
import java.util.concurrent.ConcurrentHashMap

interface StoriesService {
  suspend fun fetchActiveStoriesForOwners(ownerUids: List<String>, myUid: String): Result<List<OwnerStoryGroup>>
  fun observeActiveStoriesForOwners(ownerUids: List<String>, myUid: String): Flow<List<OwnerStoryGroup>> = flow {
    fetchActiveStoriesForOwners(ownerUids, myUid).onSuccess { emit(it) }
  }
  suspend fun createStoryFromFile(
    profile: UserProfile,
    storyId: String,
    file: File,
    fileName: String,
    mimeType: String,
  ): Result<StoryItem>
  suspend fun toggleLike(storyId: String, myUid: String): Result<List<String>>
  suspend fun deleteStory(story: StoryItem, myUid: String): Result<Unit>
  fun observeStory(storyId: String): Flow<StoryItem?> = flowOf(null)
  suspend fun recordStoryView(story: StoryItem, viewerProfile: UserProfile): Result<Unit> = Result.success(Unit)
  fun observeStoryViews(storyId: String, ownerUid: String, myUid: String): Flow<List<StoryViewRecord>> = flowOf(emptyList())
  suspend fun fetchViewerProfiles(uids: List<String>): Map<String, UserProfile> = emptyMap()
}

class FirebaseStoriesRepository(
  private val db: FirebaseFirestore,
  private val cleanupHelper: StoryCleanupHelper,
  private val imageUploader: ImageUploadService = CloudinaryImageUploader(),
  private val auth: FirebaseAuth = Firebase.auth,
) : StoriesService {

  private val cleanupExceptionHandler = kotlinx.coroutines.CoroutineExceptionHandler { _, err ->
    Log.w(TAG, "Story cleanup coroutine error: ${err.javaClass.simpleName}")
  }
  private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + cleanupExceptionHandler)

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

      Result.success(buildSortedGroups(perOwnerResults, myUid))
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.LIST, "stories")
      Result.failure(e)
    }
  }

  override fun observeActiveStoriesForOwners(
    ownerUids: List<String>,
    myUid: String,
  ): Flow<List<OwnerStoryGroup>> {
    val safeOwners = ownerUids
      .filter { it.isNotBlank() && MioConstants.SAFE_ID_REGEX.matches(it) }
      .distinct()
    if (safeOwners.isEmpty() || auth.currentUser == null) {
      return flowOf(emptyList())
    }
    val ownerFlows = safeOwners.map { ownerUid ->
      observeOwnerStories(ownerUid)
    }
    return combine(ownerFlows) { perOwnerLists ->
      buildSortedGroups(perOwnerLists.toList(), myUid)
    }
  }

  private fun observeOwnerStories(ownerUid: String): Flow<List<StoryItem>> = callbackFlow {
    if (auth.currentUser == null) {
      trySend(emptyList())
      close()
      return@callbackFlow
    }
    val reg = db.collection("stories")
      .whereEqualTo("ownerUid", ownerUid)
      .limit(MioConstants.STORIES_QUERY_LIMIT)
      .addSnapshotListener { snap, err ->
        if (err != null) {
          if (err.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
            Log.d(TAG, "Story listener skipped by privacy rules for $ownerUid")
          } else {
            Log.w(TAG, "Story listener error for $ownerUid: ${err.code}")
          }
          trySend(emptyList())
          return@addSnapshotListener
        }
        val items = snap?.toObjects(
          StoryDoc::class.java,
          DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
        )?.mapNotNull { doc -> docToStoryItem(doc) }.orEmpty()
        trySend(items)
      }
    awaitClose { reg.remove() }
  }

  private fun buildSortedGroups(
    perOwnerLists: List<List<StoryItem>>,
    myUid: String,
  ): List<OwnerStoryGroup> {
    val nowMs = System.currentTimeMillis()
    val expiredQueue = mutableListOf<StoryItem>()
    val activeByOwner = linkedMapOf<String, MutableList<StoryItem>>()

    for (items in perOwnerLists) {
      for (item in items) {
        if (item.isExpired(nowMs)) {
          expiredQueue.add(item)
        } else {
          activeByOwner.getOrPut(item.ownerUid) { mutableListOf() }.add(item)
        }
      }
    }

    if (expiredQueue.isNotEmpty()) {
      cleanupScope.launch {
        for (expired in expiredQueue) {
          runCatching {
            cleanupHelper.eraseStoryCompletely(
              storyId = expired.id,
              cloudinaryPublicId = expired.cloudinaryPublicId,
              isOwner = expired.ownerUid == myUid,
            )
          }
        }
      }
    }

    return activeByOwner.values.mapNotNull { list ->
      if (list.isEmpty()) return@mapNotNull null
      val sorted = list.distinctBy { it.id }.sortedBy { it.createdAtMs }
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
        .thenByDescending { it.latestStory?.createdAtMs ?: 0L }
    )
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
        .takeIf { it.startsWith("https://") }.orEmpty()

      val payload = buildMap<String, Any> {
        put("ownerUid", profile.uid)
        put("ownerUsername", cleanUsername)
        put("ownerDisplayName", cleanDisplay)
        if (cleanAvatarUrl.isNotEmpty()) {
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

  private val recordedViewKeys = ConcurrentHashMap.newKeySet<String>()
  private val viewerProfileCache = ConcurrentHashMap<String, UserProfile>()

  override suspend fun fetchViewerProfiles(uids: List<String>): Map<String, UserProfile> {
    val cleanUids = uids
      .filter { it.isNotBlank() && MioConstants.SAFE_ID_REGEX.matches(it) }
      .distinct()
    if (cleanUids.isEmpty() || auth.currentUser == null) return emptyMap()

    val missing = cleanUids.filter { !viewerProfileCache.containsKey(it) }
    if (missing.isNotEmpty()) {
      coroutineScope {
        missing.map { uid ->
          async {
            runCatching {
              val snap = db.collection("publicProfiles").document(uid).get().await()
              if (snap.exists()) {
                val doc = snap.toObject(
                  PublicProfileDoc::class.java,
                  DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                )
                if (doc != null && doc.uid.isNotBlank()) {
                  viewerProfileCache[uid] = UserProfile(
                    uid = doc.uid,
                    username = doc.username,
                    displayName = doc.displayName.ifBlank { doc.username },
                    avatarUrl = doc.avatarUrl,
                    photoUrl = doc.photoUrl,
                    publicKey = doc.publicKey,
                  )
                }
              }
            }
          }
        }.awaitAll()
      }
    }

    return buildMap {
      for (uid in cleanUids) {
        viewerProfileCache[uid]?.let { put(uid, it) }
      }
    }
  }

  override fun observeStory(storyId: String): Flow<StoryItem?> {
    if (!MioConstants.SAFE_ID_REGEX.matches(storyId)) return flowOf(null)
    return callbackFlow {
      if (auth.currentUser == null) {
        trySend(null)
        close()
        return@callbackFlow
      }
      val reg = db.collection("stories").document(storyId)
        .addSnapshotListener { snap, err ->
          if (err != null) {
            if (err.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
              trySend(null)
            }
            return@addSnapshotListener
          }
          if (snap == null || !snap.exists()) {
            trySend(null)
            return@addSnapshotListener
          }
          val doc = snap.toObject(StoryDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
          trySend(doc?.let { docToStoryItem(it) })
        }
      awaitClose { reg.remove() }
    }
  }

  override suspend fun recordStoryView(story: StoryItem, viewerProfile: UserProfile): Result<Unit> {
    if (story.ownerUid == viewerProfile.uid) return Result.success(Unit)
    if (!MioConstants.SAFE_ID_REGEX.matches(story.id) || !MioConstants.SAFE_ID_REGEX.matches(viewerProfile.uid)) {
      return Result.success(Unit)
    }
    val cacheKey = "${story.id}_${viewerProfile.uid}"
    if (recordedViewKeys.contains(cacheKey)) return Result.success(Unit)

    val path = "stories/${story.id}/views/${viewerProfile.uid}"
    return try {
      val signedInUid = requireUserId()
      check(signedInUid == viewerProfile.uid) { "Signed-in user mismatch." }
      val viewDocRef = db.collection("stories").document(story.id)
        .collection("views").document(viewerProfile.uid)
      val existing = runCatching { viewDocRef.get().await() }.getOrNull()
      if (existing != null && existing.exists()) {
        recordedViewKeys.add(cacheKey)
        return Result.success(Unit)
      }

      val cleanUsername = viewerProfile.username.lowercase().ifBlank { "user" }
      val cleanDisplay = viewerProfile.displayName.trim().ifBlank { cleanUsername }
        .take(MioConstants.MAX_DISPLAY_NAME_LENGTH)
      val cleanAvatar = viewerProfile.resolvedAvatarUrl().trim().take(MAX_URL_LENGTH)

      val payload = buildMap<String, Any> {
        put("viewerUid", viewerProfile.uid)
        put("viewerUsername", cleanUsername)
        put("viewerDisplayName", cleanDisplay)
        if (cleanAvatar.isNotBlank()) {
          put("viewerAvatarUrl", cleanAvatar)
        }
        put("viewedAt", FieldValue.serverTimestamp())
      }
      viewDocRef.set(payload).await()
      recordedViewKeys.add(cacheKey)
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      val root = unwrapFirestoreError(e)
      if (root is FirebaseFirestoreException && root.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
        // Doc may already exist (create-only rule) or rules may not yet be deployed; don't surface error to viewer
        recordedViewKeys.add(cacheKey)
        Result.success(Unit)
      } else {
        handleFirestoreError(e, OperationType.CREATE, path)
        Result.failure(e)
      }
    }
  }

  override fun observeStoryViews(storyId: String, ownerUid: String, myUid: String): Flow<List<StoryViewRecord>> {
    if (ownerUid != myUid || !MioConstants.SAFE_ID_REGEX.matches(storyId)) return flowOf(emptyList())
    return callbackFlow {
      if (auth.currentUser?.uid != myUid) {
        trySend(emptyList())
        close()
        return@callbackFlow
      }
      val reg = db.collection("stories").document(storyId)
        .collection("views")
        .limit(MioConstants.MAX_STORY_VIEWS_QUERY)
        .addSnapshotListener { snap, err ->
          if (err != null) {
            if (err.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
              Log.d(TAG, "Story views read skipped for $storyId")
              trySend(emptyList())
            }
            return@addSnapshotListener
          }
          val records = snap?.toObjects(
            StoryViewDoc::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          )?.mapNotNull { doc ->
            val uid = doc.viewerUid.ifBlank { doc.id }
            if (uid.isBlank()) return@mapNotNull null
            StoryViewRecord(
              viewerUid = uid,
              viewerUsername = doc.viewerUsername,
              viewerDisplayName = doc.viewerDisplayName.ifBlank { doc.viewerUsername },
              viewerAvatarUrl = doc.viewerAvatarUrl,
              viewedAtMs = doc.viewedAt?.toDate()?.time ?: System.currentTimeMillis(),
            )
          }?.sortedByDescending { it.viewedAtMs }.orEmpty()
          trySend(records)
        }
      awaitClose { reg.remove() }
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
