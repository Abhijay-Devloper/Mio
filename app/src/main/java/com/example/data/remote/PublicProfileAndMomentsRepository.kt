package com.example.data.remote

import android.util.Log
import com.example.core.config.MioConstants
import com.example.data.model.MomentDoc
import com.example.data.model.MomentItem
import com.example.data.model.PublicProfileDoc
import com.example.data.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.io.File

interface PublicProfileService {
  fun observePublicProfile(targetUid: String): Flow<PublicProfileDoc?>
  suspend fun fetchPublicProfile(targetUid: String): Result<PublicProfileDoc?>
  suspend fun syncOwnPublicProfile(
    profile: UserProfile,
    connectionsCount: Int,
    activeMipPartnerName: String?,
  )
  suspend fun uploadProfilePhoto(uid: String, jpegBytes: ByteArray): Result<String>
  suspend fun uploadProfilePhotoFile(
    uid: String,
    file: File,
    fileName: String,
    mimeType: String,
  ): Result<String> = Result.failure(UnsupportedOperationException("File upload not implemented"))
  suspend fun uploadProfileBannerFile(
    uid: String,
    file: File,
    fileName: String,
    mimeType: String,
  ): Result<String> = Result.failure(UnsupportedOperationException("File upload not implemented"))
}

interface MomentsService {
  fun observeUserMoments(targetUid: String, isOwner: Boolean): Flow<List<MomentItem>>
  suspend fun uploadAndCreateMoment(
    profile: UserProfile,
    momentId: String,
    jpegBytes: ByteArray,
    caption: String,
  ): Result<MomentItem>
  suspend fun uploadAndCreateMomentFromFile(
    profile: UserProfile,
    momentId: String,
    file: File,
    fileName: String,
    mimeType: String,
    caption: String,
  ): Result<MomentItem> = Result.failure(UnsupportedOperationException("File upload not implemented"))
  suspend fun deleteMoment(momentId: String, storagePath: String = ""): Result<Unit>
}

class FirebasePublicProfileRepository(
  private val db: FirebaseFirestore,
  private val imageUploader: ImageUploadService = CloudinaryImageUploader(),
  private val auth: FirebaseAuth = Firebase.auth,
) : PublicProfileService {

  private fun requireUserId(): String {
    return auth.currentUser?.uid
      ?: throw IllegalStateException("User must be signed in with Google.")
  }

  override fun observePublicProfile(targetUid: String): Flow<PublicProfileDoc?> = flow {
    if (targetUid.isBlank() || !MioConstants.SAFE_ID_REGEX.matches(targetUid)) {
      emit(null)
      return@flow
    }
    val path = "publicProfiles/$targetUid"
    emitAll(
      db.collection("publicProfiles").document(targetUid)
        .snapshots()
        .map { snapshot ->
          if (!snapshot.exists()) null
          else snapshot.toObject(
            PublicProfileDoc::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          )
        }
        .catch { error ->
          val root = unwrapFirestoreError(error)
          if (root == null) throw error
          handleFirestoreError(root, OperationType.GET, path)
          throw error
        }
    )
  }

  override suspend fun fetchPublicProfile(targetUid: String): Result<PublicProfileDoc?> {
    val path = "publicProfiles/$targetUid"
    return try {
      requireUserId()
      if (!MioConstants.SAFE_ID_REGEX.matches(targetUid)) {
        return Result.success(null)
      }
      val snap = db.collection("publicProfiles").document(targetUid).get().await()
      if (!snap.exists()) return Result.success(null)
      val doc = snap.toObject(
        PublicProfileDoc::class.java,
        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
      )
      Result.success(doc)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.GET, path)
      Result.failure(e)
    }
  }

  override suspend fun syncOwnPublicProfile(
    profile: UserProfile,
    connectionsCount: Int,
    activeMipPartnerName: String?,
  ) {
    val uid = profile.uid
    if (uid.isBlank() || auth.currentUser?.uid != uid) return
    if (profile.username.isBlank() || profile.publicKey.isBlank()) return

    val cleanDisplay = profile.displayName.trim().ifBlank { profile.username }
      .take(MioConstants.MAX_DISPLAY_NAME_LENGTH)
    val cleanBio = profile.bio.trim().take(MAX_BIO_LENGTH)
    val cleanCategory = profile.category.trim().take(MioConstants.MAX_PROFILE_CATEGORY_LENGTH)
    val cleanAvatarUrl = profile.resolvedAvatarUrl().trim().take(MAX_AVATAR_URL_LENGTH)
    val cleanBannerUrl = profile.bannerUrl.trim().take(MAX_AVATAR_URL_LENGTH)
    val cleanPartnerName = activeMipPartnerName?.trim()?.take(MioConstants.MAX_DISPLAY_NAME_LENGTH).orEmpty()
    val safeConnections = connectionsCount.coerceIn(0, MAX_CONNECTIONS_COUNT)
    val isMipActive = cleanPartnerName.isNotBlank()

    try {
      val docRef = db.collection("publicProfiles").document(uid)
      val snap = docRef.get().await()
      if (!snap.exists()) {
        val createPayload = buildMap<String, Any> {
          put("uid", uid)
          put("username", profile.username.lowercase())
          put("displayName", cleanDisplay)
          put("publicKey", profile.publicKey)
          put("bio", cleanBio)
          if (cleanCategory.isNotBlank()) {
            put("category", cleanCategory)
          }
          if (cleanAvatarUrl.isNotBlank()) {
            put("avatarUrl", cleanAvatarUrl)
          }
          if (cleanBannerUrl.isNotBlank()) {
            put("bannerUrl", cleanBannerUrl)
          }
          put("connectionsCount", safeConnections)
          put("mipActive", isMipActive)
          put("isPrivate", profile.isPrivate)
          if (cleanPartnerName.isNotBlank()) {
            put("mipPartnerName", cleanPartnerName)
          }
          put("createdAt", FieldValue.serverTimestamp())
          put("updatedAt", FieldValue.serverTimestamp())
        }
        docRef.set(createPayload).await()
      } else {
        val existing = snap.toObject(PublicProfileDoc::class.java)
        val needsUpdate = existing == null ||
          existing.username != profile.username.lowercase() ||
          existing.displayName != cleanDisplay ||
          existing.bio != cleanBio ||
          existing.category != cleanCategory ||
          (cleanAvatarUrl.isNotBlank() && existing.resolvedAvatarUrl() != cleanAvatarUrl) ||
          (cleanBannerUrl.isNotBlank() && existing.bannerUrl != cleanBannerUrl) ||
          existing.publicKey != profile.publicKey ||
          existing.connectionsCount != safeConnections ||
          existing.mipActive != isMipActive ||
          existing.mipPartnerName != cleanPartnerName ||
          existing.isPrivate != profile.isPrivate

        if (needsUpdate) {
          val updatePayload = buildMap<String, Any> {
            put("username", profile.username.lowercase())
            put("displayName", cleanDisplay)
            put("publicKey", profile.publicKey)
            put("bio", cleanBio)
            put("category", cleanCategory)
            if (cleanAvatarUrl.isNotBlank()) {
              put("avatarUrl", cleanAvatarUrl)
            }
            if (cleanBannerUrl.isNotBlank()) {
              put("bannerUrl", cleanBannerUrl)
            }
            put("connectionsCount", safeConnections)
            put("mipActive", isMipActive)
            put("mipPartnerName", cleanPartnerName)
            put("isPrivate", profile.isPrivate)
            put("updatedAt", FieldValue.serverTimestamp())
          }
          docRef.update(updatePayload).await()
        }
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w(TAG, "Public profile sync skipped: ${e.javaClass.simpleName}")
    }
  }

  override suspend fun uploadProfilePhoto(uid: String, jpegBytes: ByteArray): Result<String> {
    return try {
      val signedInUid = requireUserId()
      check(signedInUid == uid) { "Signed-in user mismatch." }
      require(jpegBytes.isNotEmpty() && jpegBytes.size <= MAX_UPLOAD_BYTES) {
        "Photo size must be under 8 MB."
      }

      val secureUrl = imageUploader.uploadImage(
        jpegBytes = jpegBytes,
        fileName = "avatar_${uid}.jpg",
      ).getOrThrow().take(MAX_AVATAR_URL_LENGTH)

      persistAvatarUrl(uid, secureUrl)
      Result.success(secureUrl)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w(TAG, "Profile photo upload failed: ${e.javaClass.simpleName}")
      Result.failure(e)
    }
  }

  override suspend fun uploadProfilePhotoFile(
    uid: String,
    file: File,
    fileName: String,
    mimeType: String,
  ): Result<String> {
    return try {
      val signedInUid = requireUserId()
      check(signedInUid == uid) { "Signed-in user mismatch." }
      require(file.exists() && file.length() in 1L..MAX_UPLOAD_BYTES.toLong()) {
        "Photo size must be under 8 MB."
      }

      val secureUrl = imageUploader.uploadImageFile(
        file = file,
        fileName = fileName,
        mimeType = mimeType,
      ).getOrThrow().take(MAX_AVATAR_URL_LENGTH)

      persistAvatarUrl(uid, secureUrl)
      Result.success(secureUrl)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w(TAG, "Profile photo file upload failed: ${e.javaClass.simpleName}")
      Result.failure(e)
    }
  }

  override suspend fun uploadProfileBannerFile(
    uid: String,
    file: File,
    fileName: String,
    mimeType: String,
  ): Result<String> {
    return try {
      val signedInUid = requireUserId()
      check(signedInUid == uid) { "Signed-in user mismatch." }
      require(file.exists() && file.length() in 1L..MAX_UPLOAD_BYTES.toLong()) {
        "Photo size must be under 8 MB."
      }

      val secureUrl = imageUploader.uploadImageFile(
        file = file,
        fileName = fileName,
        mimeType = mimeType,
      ).getOrThrow().take(MAX_AVATAR_URL_LENGTH)

      persistBannerUrl(uid, secureUrl)
      Result.success(secureUrl)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w(TAG, "Profile banner file upload failed: ${e.javaClass.simpleName}")
      Result.failure(e)
    }
  }

  private suspend fun persistAvatarUrl(uid: String, secureUrl: String) {
    persistProfileMediaField(uid = uid, field = "avatarUrl", secureUrl = secureUrl)
  }

  private suspend fun persistBannerUrl(uid: String, secureUrl: String) {
    persistProfileMediaField(uid = uid, field = "bannerUrl", secureUrl = secureUrl)
  }

  private suspend fun persistProfileMediaField(
    uid: String,
    field: String,
    secureUrl: String,
  ) {
    db.collection("users").document(uid)
      .update(
        mapOf(
          field to secureUrl,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()

    val pubRef = db.collection("publicProfiles").document(uid)
    val pubSnap = pubRef.get().await()
    if (pubSnap.exists()) {
      pubRef.update(
        mapOf(
          field to secureUrl,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
    } else {
      val userDoc = db.collection("users").document(uid).get().await()
        .toObject(UserProfile::class.java)
      if (userDoc != null && userDoc.username.isNotBlank() && userDoc.publicKey.isNotBlank()) {
        val cleanDisplay = userDoc.displayName.trim().ifBlank { userDoc.username }
          .take(MioConstants.MAX_DISPLAY_NAME_LENGTH)
        val cleanAvatar = if (field == "avatarUrl") secureUrl else userDoc.resolvedAvatarUrl().trim().take(MAX_AVATAR_URL_LENGTH)
        val cleanBanner = if (field == "bannerUrl") secureUrl else userDoc.bannerUrl.trim().take(MAX_AVATAR_URL_LENGTH)
        val createPayload = buildMap<String, Any> {
          put("uid", uid)
          put("username", userDoc.username.lowercase())
          put("displayName", cleanDisplay)
          put("publicKey", userDoc.publicKey)
          put("bio", userDoc.bio.trim().take(MAX_BIO_LENGTH))
          val cleanCategory = userDoc.category.trim().take(MioConstants.MAX_PROFILE_CATEGORY_LENGTH)
          if (cleanCategory.isNotBlank()) {
            put("category", cleanCategory)
          }
          if (cleanAvatar.isNotBlank()) {
            put("avatarUrl", cleanAvatar)
          }
          if (cleanBanner.isNotBlank()) {
            put("bannerUrl", cleanBanner)
          }
          put("connectionsCount", 0)
          put("mipActive", userDoc.mipPartnerUid.isNotBlank())
          put("isPrivate", userDoc.isPrivate)
          put("createdAt", FieldValue.serverTimestamp())
          put("updatedAt", FieldValue.serverTimestamp())
        }
        pubRef.set(createPayload).await()
      }
    }
  }

  private companion object {
    const val TAG = "PublicProfileRepo"
    const val MAX_BIO_LENGTH = 200
    const val MAX_AVATAR_URL_LENGTH = 1024
    const val MAX_CONNECTIONS_COUNT = 1000
    const val MAX_UPLOAD_BYTES = 8 * 1024 * 1024
  }
}

class FirebaseMomentsRepository(
  private val db: FirebaseFirestore,
  private val imageUploader: ImageUploadService = CloudinaryImageUploader(),
  private val auth: FirebaseAuth = Firebase.auth,
) : MomentsService {

  private fun requireUserId(): String {
    return auth.currentUser?.uid
      ?: throw IllegalStateException("User must be signed in with Google.")
  }

  override fun observeUserMoments(targetUid: String, isOwner: Boolean): Flow<List<MomentItem>> = flow {
    if (targetUid.isBlank() || !MioConstants.SAFE_ID_REGEX.matches(targetUid)) {
      emit(emptyList())
      return@flow
    }
    val baseQuery = db.collection("moments")
      .whereEqualTo("authorUid", targetUid)
    val query = if (isOwner) {
      baseQuery.limit(MOMENTS_QUERY_LIMIT)
    } else {
      baseQuery.whereEqualTo("visibility", VISIBILITY_PUBLIC).limit(MOMENTS_QUERY_LIMIT)
    }

    emitAll(
      query.snapshots()
        .map { snapshot ->
          snapshot.toObjects(
            MomentDoc::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          ).map { doc ->
            val avatar = doc.resolvedAuthorAvatarUrl()
            MomentItem(
              id = doc.id,
              authorUid = doc.authorUid,
              authorUsername = doc.authorUsername,
              authorDisplayName = doc.authorDisplayName,
              authorAvatarUrl = avatar,
              authorPhotoUrl = avatar,
              imageUrl = doc.imageUrl,
              storagePath = doc.storagePath,
              caption = doc.caption,
              createdAtMs = doc.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
            )
          }.sortedByDescending { it.createdAtMs }
        }
        .catch { error ->
          val root = unwrapFirestoreError(error)
          if (root == null) throw error
          handleFirestoreError(root, OperationType.LIST, "moments")
          throw error
        }
    )
  }

  override suspend fun uploadAndCreateMoment(
    profile: UserProfile,
    momentId: String,
    jpegBytes: ByteArray,
    caption: String,
  ): Result<MomentItem> {
    val path = "moments/$momentId"
    return try {
      val signedInUid = requireUserId()
      check(signedInUid == profile.uid) { "Signed-in user mismatch." }
      require(MioConstants.SAFE_ID_REGEX.matches(momentId)) { "Invalid moment identifier." }
      require(jpegBytes.isNotEmpty() && jpegBytes.size <= MAX_UPLOAD_BYTES) {
        "Moment image must be under 8 MB."
      }

      val cleanCaption = caption.trim().take(MioConstants.MAX_MOMENT_CAPTION_LENGTH)
      val cleanUsername = profile.username.lowercase().ifBlank { "user" }
      val cleanDisplay = profile.displayName.trim().ifBlank { cleanUsername }
        .take(MioConstants.MAX_DISPLAY_NAME_LENGTH)
      val cleanAvatarUrl = profile.resolvedAvatarUrl().trim().take(MAX_AVATAR_URL_LENGTH)

      val imageUrl = imageUploader.uploadImage(
        jpegBytes = jpegBytes,
        fileName = "moment_${momentId}.jpg",
      ).getOrThrow().take(MAX_AVATAR_URL_LENGTH)

      createMomentDocument(
        profile = profile,
        momentId = momentId,
        imageUrl = imageUrl,
        caption = cleanCaption,
        cleanUsername = cleanUsername,
        cleanDisplay = cleanDisplay,
        cleanAvatarUrl = cleanAvatarUrl,
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  override suspend fun uploadAndCreateMomentFromFile(
    profile: UserProfile,
    momentId: String,
    file: File,
    fileName: String,
    mimeType: String,
    caption: String,
  ): Result<MomentItem> {
    val path = "moments/$momentId"
    return try {
      val signedInUid = requireUserId()
      check(signedInUid == profile.uid) { "Signed-in user mismatch." }
      require(MioConstants.SAFE_ID_REGEX.matches(momentId)) { "Invalid moment identifier." }
      require(file.exists() && file.length() in 1L..MAX_UPLOAD_BYTES.toLong()) {
        "Moment image must be under 8 MB."
      }

      val cleanCaption = caption.trim().take(MioConstants.MAX_MOMENT_CAPTION_LENGTH)
      val cleanUsername = profile.username.lowercase().ifBlank { "user" }
      val cleanDisplay = profile.displayName.trim().ifBlank { cleanUsername }
        .take(MioConstants.MAX_DISPLAY_NAME_LENGTH)
      val cleanAvatarUrl = profile.resolvedAvatarUrl().trim().take(MAX_AVATAR_URL_LENGTH)

      val imageUrl = imageUploader.uploadImageFile(
        file = file,
        fileName = fileName,
        mimeType = mimeType,
      ).getOrThrow().take(MAX_AVATAR_URL_LENGTH)

      createMomentDocument(
        profile = profile,
        momentId = momentId,
        imageUrl = imageUrl,
        caption = cleanCaption,
        cleanUsername = cleanUsername,
        cleanDisplay = cleanDisplay,
        cleanAvatarUrl = cleanAvatarUrl,
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  private suspend fun createMomentDocument(
    profile: UserProfile,
    momentId: String,
    imageUrl: String,
    caption: String,
    cleanUsername: String,
    cleanDisplay: String,
    cleanAvatarUrl: String,
  ): Result<MomentItem> {
    val payload = buildMap<String, Any> {
      put("authorUid", profile.uid)
      put("authorUsername", cleanUsername)
      put("authorDisplayName", cleanDisplay)
      if (cleanAvatarUrl.isNotBlank()) {
        put("authorAvatarUrl", cleanAvatarUrl)
      }
      put("imageUrl", imageUrl)
      put("caption", caption)
      put("visibility", VISIBILITY_PUBLIC)
      put("createdAt", FieldValue.serverTimestamp())
      put("updatedAt", FieldValue.serverTimestamp())
    }

    db.collection("moments").document(momentId).set(payload).await()

    return Result.success(
      MomentItem(
        id = momentId,
        authorUid = profile.uid,
        authorUsername = cleanUsername,
        authorDisplayName = cleanDisplay,
        authorAvatarUrl = cleanAvatarUrl,
        authorPhotoUrl = cleanAvatarUrl,
        imageUrl = imageUrl,
        caption = caption,
        createdAtMs = System.currentTimeMillis(),
      )
    )
  }

  override suspend fun deleteMoment(momentId: String, storagePath: String): Result<Unit> {
    val path = "moments/$momentId"
    return try {
      requireUserId()
      if (momentId.isNotBlank() && MioConstants.SAFE_ID_REGEX.matches(momentId)) {
        db.collection("moments").document(momentId).delete().await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
  }

  private companion object {
    const val MOMENTS_QUERY_LIMIT = 30L
    const val VISIBILITY_PUBLIC = "public"
    const val MAX_AVATAR_URL_LENGTH = 1024
    const val MAX_UPLOAD_BYTES = 8 * 1024 * 1024
  }
}
