package com.example.data.remote

import android.util.Log
import com.example.core.config.MioConstants
import com.example.core.notifications.DeviceLocationResolver
import com.example.data.model.AppNotificationDoc
import com.example.data.model.AppNotificationItem
import com.example.data.model.AppNotificationType
import com.example.data.model.DeviceSessionDoc
import com.example.data.model.LoginAlertDecision
import com.example.data.model.StoryItem
import com.example.data.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await

interface NotificationsService {
  fun observeNotifications(uid: String): Flow<List<AppNotificationItem>>
  fun observeCurrentSessionRevoked(uid: String, deviceId: String): Flow<Boolean>
  suspend fun registerCurrentDeviceSession(uid: String, deviceId: String): Result<Unit>
  suspend fun removeSession(uid: String, deviceId: String): Result<Unit>
  suspend fun createStoryLikeNotification(story: StoryItem, actor: UserProfile): Result<Unit>
  suspend fun removeStoryLikeNotification(storyId: String, ownerUid: String, actorUid: String): Result<Unit>
  suspend fun createStoryCommentNotification(
    story: StoryItem,
    actor: UserProfile,
    chatId: String,
    commentText: String,
  ): Result<Unit>
  suspend fun markSocialNotificationsRead(uid: String, notificationIds: List<String>): Result<Unit>
  suspend fun markLoginAlertOkay(uid: String, notificationId: String): Result<Unit>
  suspend fun logoutOtherDeviceFromAlert(
    uid: String,
    notificationId: String,
    targetDeviceId: String,
    currentDeviceId: String,
  ): Result<Unit>
}

class FirebaseNotificationsRepository(
  private val db: FirebaseFirestore,
  private val auth: FirebaseAuth = Firebase.auth,
) : NotificationsService {

  private fun requireUserId(): String {
    return auth.currentUser?.uid
      ?: throw IllegalStateException("User must be signed in with Google.")
  }

  override fun observeNotifications(uid: String): Flow<List<AppNotificationItem>> {
    if (uid.isBlank() || !MioConstants.SAFE_ID_REGEX.matches(uid)) {
      return flowOf(emptyList())
    }
    return callbackFlow {
      if (auth.currentUser?.uid != uid) {
        trySend(emptyList())
        close()
        return@callbackFlow
      }
      val reg = db.collection("users").document(uid)
        .collection("notifications")
        .orderBy("createdAt", Query.Direction.DESCENDING)
        .limit(MioConstants.NOTIFICATIONS_QUERY_LIMIT)
        .addSnapshotListener { snap, err ->
          if (err != null) {
            close(err)
            return@addSnapshotListener
          }
          val items = snap?.toObjects(
            AppNotificationDoc::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          )?.mapNotNull { doc -> docToNotificationItem(doc) }.orEmpty()
          trySend(items)
        }
      awaitClose { reg.remove() }
    }
  }

  override fun observeCurrentSessionRevoked(uid: String, deviceId: String): Flow<Boolean> {
    if (
      uid.isBlank() ||
      deviceId.isBlank() ||
      !MioConstants.SAFE_ID_REGEX.matches(uid) ||
      !MioConstants.SAFE_ID_REGEX.matches(deviceId)
    ) {
      return flowOf(false)
    }
    return callbackFlow {
      if (auth.currentUser?.uid != uid) {
        trySend(false)
        close()
        return@callbackFlow
      }
      val reg = db.collection("users").document(uid)
        .collection("sessions").document(deviceId)
        .addSnapshotListener { snap, err ->
          if (err != null) {
            if (err.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) {
              Log.w(TAG, "Session listener error: ${err.code}")
            }
            return@addSnapshotListener
          }
          val doc = snap?.toObject(
            DeviceSessionDoc::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          )
          if (doc?.status == SESSION_STATUS_REVOKED) {
            trySend(true)
          }
        }
      awaitClose { reg.remove() }
    }
  }

  override suspend fun registerCurrentDeviceSession(uid: String, deviceId: String): Result<Unit> {
    val path = "users/$uid/sessions/$deviceId"
    return try {
      val signedInUid = requireUserId()
      check(signedInUid == uid) { "Signed-in user mismatch." }
      require(MioConstants.SAFE_ID_REGEX.matches(deviceId)) { "Invalid device identifier." }

      val sessionsRef = db.collection("users").document(uid).collection("sessions")
      val existingCurrentSnap = sessionsRef.document(deviceId).get().await()
      val existingCurrent = existingCurrentSnap.toObject(
        DeviceSessionDoc::class.java,
        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
      )

      // Never auto-reactivate a session that another device remotely revoked;
      // the session revocation listener will sign this device out immediately.
      if (existingCurrent?.status == SESSION_STATUS_REVOKED) {
        return Result.success(Unit)
      }

      val deviceModel = DeviceLocationResolver.resolveDeviceModel()
      val osVersion = DeviceLocationResolver.resolveOsVersion()
      val locationLabel = DeviceLocationResolver.resolveApproximateLocation()

      if (existingCurrentSnap.exists()) {
        sessionsRef.document(deviceId).update(
          mapOf(
            "deviceModel" to deviceModel,
            "osVersion" to osVersion,
            "locationLabel" to locationLabel,
            "lastActiveAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ).await()
        return Result.success(Unit)
      }

      // First time this install signs in: check if another active session exists
      val otherSessionsSnap = sessionsRef
        .limit(MioConstants.SESSIONS_QUERY_LIMIT)
        .get()
        .await()
      val hasOtherActiveSession = otherSessionsSnap.documents.any { doc ->
        doc.id != deviceId && doc.getString("status") == SESSION_STATUS_ACTIVE
      }

      val sessionPayload = mapOf(
        "uid" to uid,
        "deviceId" to deviceId,
        "deviceModel" to deviceModel,
        "osVersion" to osVersion,
        "locationLabel" to locationLabel,
        "status" to SESSION_STATUS_ACTIVE,
        "loginAt" to FieldValue.serverTimestamp(),
        "lastActiveAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
      )
      sessionsRef.document(deviceId).set(sessionPayload).await()

      if (hasOtherActiveSession) {
        val alertId = loginAlertDocId(deviceId)
        val alertPayload = mapOf(
          "recipientUid" to uid,
          "type" to AppNotificationType.NEW_DEVICE_LOGIN.wire,
          "actorUid" to uid,
          "targetDeviceId" to deviceId,
          "deviceModel" to deviceModel,
          "osVersion" to osVersion,
          "locationLabel" to locationLabel,
          "loginDecision" to LoginAlertDecision.PENDING.wire,
          "read" to false,
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
        db.collection("users").document(uid)
          .collection("notifications").document(alertId)
          .set(alertPayload)
          .await()
      }

      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  override suspend fun removeSession(uid: String, deviceId: String): Result<Unit> {
    if (uid.isBlank() || deviceId.isBlank()) return Result.success(Unit)
    if (!MioConstants.SAFE_ID_REGEX.matches(uid) || !MioConstants.SAFE_ID_REGEX.matches(deviceId)) {
      return Result.success(Unit)
    }
    val path = "users/$uid/sessions/$deviceId"
    return try {
      if (auth.currentUser?.uid != uid) return Result.success(Unit)
      db.collection("users").document(uid)
        .collection("sessions").document(deviceId)
        .delete()
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w(TAG, "Could not remove device session: ${e.javaClass.simpleName}")
      Result.failure(e)
    }
  }

  override suspend fun createStoryLikeNotification(
    story: StoryItem,
    actor: UserProfile,
  ): Result<Unit> {
    if (story.ownerUid == actor.uid || story.ownerUid.isBlank() || story.id.isBlank()) {
      return Result.success(Unit)
    }
    val notifId = storyLikeDocId(story.id, actor.uid)
    val path = "users/${story.ownerUid}/notifications/$notifId"
    return try {
      val signedInUid = requireUserId()
      check(signedInUid == actor.uid) { "Signed-in user mismatch." }
      require(MioConstants.SAFE_ID_REGEX.matches(story.id)) { "Invalid story identifier." }
      require(MioConstants.SAFE_ID_REGEX.matches(story.ownerUid)) { "Invalid owner identifier." }

      val cleanAvatar = actor.resolvedAvatarUrl().trim().take(MAX_URL_LENGTH)
        .takeIf { it.startsWith("https://") }.orEmpty()
      val cleanStoryUrl = story.imageUrl.trim().take(MAX_URL_LENGTH)
        .takeIf { it.startsWith("https://") }.orEmpty()

      val payload = buildMap<String, Any> {
        put("recipientUid", story.ownerUid)
        put("type", AppNotificationType.STORY_LIKE.wire)
        put("actorUid", actor.uid)
        put("actorUsername", actor.username.lowercase().take(MAX_USERNAME_LENGTH))
        put("actorDisplayName", actor.displayName.trim().ifBlank { actor.username }.take(MioConstants.MAX_DISPLAY_NAME_LENGTH))
        if (cleanAvatar.isNotEmpty()) put("actorAvatarUrl", cleanAvatar)
        put("storyId", story.id)
        if (cleanStoryUrl.isNotEmpty()) put("storyImageUrl", cleanStoryUrl)
        put("read", false)
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
      }

      db.collection("users").document(story.ownerUid)
        .collection("notifications").document(notifId)
        .set(payload)
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w(TAG, "Story like notification skipped: ${e.javaClass.simpleName}")
      Result.failure(e)
    }
  }

  override suspend fun removeStoryLikeNotification(
    storyId: String,
    ownerUid: String,
    actorUid: String,
  ): Result<Unit> {
    if (storyId.isBlank() || ownerUid.isBlank() || actorUid.isBlank() || ownerUid == actorUid) {
      return Result.success(Unit)
    }
    val notifId = storyLikeDocId(storyId, actorUid)
    val path = "users/$ownerUid/notifications/$notifId"
    return try {
      if (auth.currentUser?.uid != actorUid) return Result.success(Unit)
      db.collection("users").document(ownerUid)
        .collection("notifications").document(notifId)
        .delete()
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.d(TAG, "Story unlike notification delete skipped ($path): ${e.javaClass.simpleName}")
      Result.failure(e)
    }
  }

  override suspend fun createStoryCommentNotification(
    story: StoryItem,
    actor: UserProfile,
    chatId: String,
    commentText: String,
  ): Result<Unit> {
    val cleanComment = commentText.trim().take(MioConstants.MAX_NOTIFICATION_COMMENT_LENGTH)
    if (
      cleanComment.isEmpty() ||
      story.ownerUid == actor.uid ||
      !MioConstants.SAFE_ID_REGEX.matches(story.id) ||
      !MioConstants.SAFE_ID_REGEX.matches(story.ownerUid) ||
      !MioConstants.SAFE_ID_REGEX.matches(chatId)
    ) {
      return Result.success(Unit)
    }
    val notifId = "storycomment_${story.id}_${System.currentTimeMillis()}"
    val path = "users/${story.ownerUid}/notifications/$notifId"
    return try {
      val signedInUid = requireUserId()
      check(signedInUid == actor.uid) { "Signed-in user mismatch." }

      val cleanAvatar = actor.resolvedAvatarUrl().trim().take(MAX_URL_LENGTH)
        .takeIf { it.startsWith("https://") }.orEmpty()
      val cleanStoryUrl = story.imageUrl.trim().take(MAX_URL_LENGTH)
        .takeIf { it.startsWith("https://") }.orEmpty()

      val payload = buildMap<String, Any> {
        put("recipientUid", story.ownerUid)
        put("type", AppNotificationType.STORY_COMMENT.wire)
        put("actorUid", actor.uid)
        put("actorUsername", actor.username.lowercase().take(MAX_USERNAME_LENGTH))
        put("actorDisplayName", actor.displayName.trim().ifBlank { actor.username }.take(MioConstants.MAX_DISPLAY_NAME_LENGTH))
        if (cleanAvatar.isNotEmpty()) put("actorAvatarUrl", cleanAvatar)
        put("storyId", story.id)
        if (cleanStoryUrl.isNotEmpty()) put("storyImageUrl", cleanStoryUrl)
        put("commentText", cleanComment)
        put("chatId", chatId)
        put("read", false)
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
      }

      db.collection("users").document(story.ownerUid)
        .collection("notifications").document(notifId)
        .set(payload)
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w(TAG, "Story comment notification skipped ($path): ${e.javaClass.simpleName}")
      Result.failure(e)
    }
  }

  override suspend fun markSocialNotificationsRead(
    uid: String,
    notificationIds: List<String>,
  ): Result<Unit> {
    val safeIds = notificationIds
      .filter { it.isNotBlank() && MioConstants.SAFE_ID_REGEX.matches(it) }
      .distinct()
      .take(MioConstants.NOTIFICATIONS_QUERY_LIMIT.toInt())
    if (safeIds.isEmpty()) return Result.success(Unit)
    return try {
      val signedInUid = requireUserId()
      check(signedInUid == uid) { "Signed-in user mismatch." }
      val notifCollection = db.collection("users").document(uid).collection("notifications")
      val batch = db.batch()
      for (id in safeIds) {
        batch.update(
          notifCollection.document(id),
          mapOf(
            "read" to true,
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )
      }
      batch.commit().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, "users/$uid/notifications")
      Result.failure(e)
    }
  }

  override suspend fun markLoginAlertOkay(
    uid: String,
    notificationId: String,
  ): Result<Unit> {
    val path = "users/$uid/notifications/$notificationId"
    return try {
      val signedInUid = requireUserId()
      check(signedInUid == uid) { "Signed-in user mismatch." }
      require(MioConstants.SAFE_ID_REGEX.matches(notificationId)) { "Invalid notification identifier." }

      val notifRef = db.collection("users").document(uid)
        .collection("notifications").document(notificationId)
      db.runTransaction { tx ->
        val snap = tx.get(notifRef)
        if (!snap.exists()) {
          throw IllegalStateException("Notification no longer exists.")
        }
        val currentDecision = LoginAlertDecision.fromWire(snap.getString("loginDecision"))
        when (currentDecision) {
          LoginAlertDecision.LOGGED_OUT -> {
            throw IllegalStateException("This device has already been logged out.")
          }
          LoginAlertDecision.OKAY -> {
            // Preserve the original loginDecidedAt timestamp so the 1-hour reopen deadline cannot be extended.
            tx.update(
              notifRef,
              mapOf(
                "read" to true,
                "updatedAt" to FieldValue.serverTimestamp(),
              ),
            )
          }
          LoginAlertDecision.PENDING -> {
            tx.update(
              notifRef,
              mapOf(
                "read" to true,
                "loginDecision" to LoginAlertDecision.OKAY.wire,
                "loginDecidedAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
              ),
            )
          }
        }
      }.await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  override suspend fun logoutOtherDeviceFromAlert(
    uid: String,
    notificationId: String,
    targetDeviceId: String,
    currentDeviceId: String,
  ): Result<Unit> {
    val path = "users/$uid/notifications/$notificationId"
    return try {
      val signedInUid = requireUserId()
      check(signedInUid == uid) { "Signed-in user mismatch." }
      require(MioConstants.SAFE_ID_REGEX.matches(notificationId)) { "Invalid notification identifier." }
      require(MioConstants.SAFE_ID_REGEX.matches(targetDeviceId)) { "Invalid device identifier." }
      require(MioConstants.SAFE_ID_REGEX.matches(currentDeviceId)) { "Invalid current device identifier." }
      check(targetDeviceId != currentDeviceId) { "Cannot log out the current device from this alert." }

      val notifRef = db.collection("users").document(uid)
        .collection("notifications").document(notificationId)
      val sessionRef = db.collection("users").document(uid)
        .collection("sessions").document(targetDeviceId)

      db.runTransaction { tx ->
        val notifSnap = tx.get(notifRef)
        if (!notifSnap.exists()) {
          throw IllegalStateException("Notification no longer exists.")
        }
        val currentDecision = LoginAlertDecision.fromWire(notifSnap.getString("loginDecision"))
        if (currentDecision == LoginAlertDecision.LOGGED_OUT) {
          return@runTransaction
        }
        if (currentDecision == LoginAlertDecision.OKAY) {
          val decidedAtMs = notifSnap.getTimestamp("loginDecidedAt")?.toDate()?.time ?: 0L
          if (decidedAtMs <= 0L || (System.currentTimeMillis() - decidedAtMs) > MioConstants.LOGIN_ALERT_REOPEN_WINDOW_MS) {
            throw IllegalStateException("The 1-hour review window has ended.")
          }
        }

        val sessionSnap = tx.get(sessionRef)
        if (sessionSnap.exists() && sessionSnap.getString("status") == SESSION_STATUS_ACTIVE) {
          tx.update(
            sessionRef,
            mapOf(
              "status" to SESSION_STATUS_REVOKED,
              "revokedByDeviceId" to currentDeviceId,
              "revokedAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          )
        }

        tx.update(
          notifRef,
          mapOf(
            "read" to true,
            "loginDecision" to LoginAlertDecision.LOGGED_OUT.wire,
            "loginDecidedAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )
      }.await()

      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  private fun docToNotificationItem(doc: AppNotificationDoc): AppNotificationItem? {
    if (doc.id.isBlank() || doc.recipientUid.isBlank()) return null
    val type = AppNotificationType.fromWire(doc.type) ?: return null
    return AppNotificationItem(
      id = doc.id,
      recipientUid = doc.recipientUid,
      type = type,
      actorUid = doc.actorUid,
      actorUsername = doc.actorUsername,
      actorDisplayName = doc.actorDisplayName,
      actorAvatarUrl = doc.actorAvatarUrl,
      storyId = doc.storyId,
      storyImageUrl = doc.storyImageUrl,
      commentText = doc.commentText,
      chatId = doc.chatId,
      targetDeviceId = doc.targetDeviceId,
      deviceModel = doc.deviceModel,
      osVersion = doc.osVersion,
      locationLabel = doc.locationLabel,
      loginDecision = LoginAlertDecision.fromWire(doc.loginDecision),
      loginDecidedAtMs = doc.loginDecidedAt?.toDate()?.time ?: 0L,
      read = doc.read,
      createdAtMs = doc.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
    )
  }

  companion object {
    private const val TAG = "NotificationsRepo"
    private const val MAX_URL_LENGTH = 1024
    private const val MAX_USERNAME_LENGTH = 32
    const val SESSION_STATUS_ACTIVE = "active"
    const val SESSION_STATUS_REVOKED = "revoked"

    fun storyLikeDocId(storyId: String, actorUid: String): String =
      "storylike_${storyId}_$actorUid".take(128)

    fun loginAlertDocId(deviceId: String): String =
      "login_$deviceId".take(128)
  }
}
