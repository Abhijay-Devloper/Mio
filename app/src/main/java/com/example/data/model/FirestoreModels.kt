package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UsernameClaim(
  @DocumentId val id: String = "",
  val uid: String = "",
  val username: String = "",
  val displayName: String = "",
  val publicKey: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class UserProfile(
  @DocumentId val id: String = "",
  val uid: String = "",
  val username: String = "",
  val displayName: String = "",
  val bio: String = "",
  val category: String = "",
  val avatarUrl: String = "",
  val photoUrl: String = "",
  val bannerUrl: String = "",
  val publicKey: String = "",
  val ageConfirmed: Boolean = false,
  val ageConfirmedAt: Timestamp? = null,
  val mipPartnerUid: String = "",
  val mipChatId: String = "",
  val mipCooldownUntil: Timestamp? = null,
  val fcmToken: String = "",
  val notificationsEnabled: Boolean = true,
  val callNotificationsEnabled: Boolean = true,
  val muteAllUntilMs: Long = 0L,
  val isPrivate: Boolean = false,
  val saveToGalleryDefault: Boolean = true,
  val activeNowEnabled: Boolean = true,
  val lastActiveEnabled: Boolean = true,
  val readReceiptsEnabled: Boolean = true,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  fun resolvedAvatarUrl(): String = avatarUrl.ifBlank { photoUrl }
}

@Keep
@IgnoreExtraProperties
data class BlockRecord(
  @DocumentId val id: String = "",
  val blockedUid: String = "",
  val blockedUsername: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ChatThreadDoc(
  @DocumentId val id: String = "",
  val participantUids: List<String> = emptyList(),
  val initiatorUid: String = "",
  val status: String = "pending",
  val participantUsernames: Map<String, String> = emptyMap(),
  val participantDisplayNames: Map<String, String> = emptyMap(),
  val participantPublicKeys: Map<String, String> = emptyMap(),
  val blockedBy: List<String> = emptyList(),
  val typingBy: Map<String, Boolean> = emptyMap(),
  val unreadCounts: Map<String, Long> = emptyMap(),
  val lastMessageCiphertext: String = "",
  val lastMessageNonce: String = "",
  val lastMessageSenderUid: String = "",
  val lastMessageType: String = "",
  val lastMessageStatus: String = "",
  val lastMessageAt: Timestamp? = null,
  val lastReadAtBy: Map<String, Timestamp?> = emptyMap(),
  val lastDeliveredMessageIdBy: Map<String, String> = emptyMap(),
  val lastReadMessageIdBy: Map<String, String> = emptyMap(),
  val mipStatus: String = "none",
  val mipSenderUid: String = "",
  val mipCiphertext: String = "",
  val mipNonce: String = "",
  val mipUpdatedAt: Timestamp? = null,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ChatMessageDoc(
  @DocumentId val id: String = "",
  val chatId: String = "",
  val senderUid: String = "",
  val recipientUid: String = "",
  val participantUids: List<String> = emptyList(),
  val type: String = "text",
  val ciphertext: String = "",
  val nonce: String = "",
  val moodId: String? = null,
  val status: String = "sent",
  val deletedFor: List<String> = emptyList(),
  val deletedForEveryone: Boolean = false,
  val reactions: Map<String, String> = emptyMap(),
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
  val expiresAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class PublicProfileDoc(
  @DocumentId val id: String = "",
  val uid: String = "",
  val username: String = "",
  val displayName: String = "",
  val bio: String = "",
  val category: String = "",
  val avatarUrl: String = "",
  val photoUrl: String = "",
  val bannerUrl: String = "",
  val publicKey: String = "",
  val connectionsCount: Int = 0,
  val mipActive: Boolean = false,
  val mipPartnerName: String = "",
  val isPrivate: Boolean = false,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  fun resolvedAvatarUrl(): String = avatarUrl.ifBlank { photoUrl }
}

@Keep
@IgnoreExtraProperties
data class MomentDoc(
  @DocumentId val id: String = "",
  val authorUid: String = "",
  val authorUsername: String = "",
  val authorDisplayName: String = "",
  val authorAvatarUrl: String = "",
  val authorPhotoUrl: String = "",
  val imageUrl: String = "",
  val storagePath: String = "",
  val caption: String = "",
  val visibility: String = "public",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  fun resolvedAuthorAvatarUrl(): String = authorAvatarUrl.ifBlank { authorPhotoUrl }
}

@Keep
@IgnoreExtraProperties
data class StoryDoc(
  @DocumentId val id: String = "",
  val ownerUid: String = "",
  val ownerUsername: String = "",
  val ownerDisplayName: String = "",
  val ownerAvatarUrl: String = "",
  val imageUrl: String = "",
  val cloudinaryPublicId: String = "",
  val likes: List<String> = emptyList(),
  @ServerTimestamp val createdAt: Timestamp? = null,
  val expiresAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class StoryViewDoc(
  @DocumentId val id: String = "",
  val viewerUid: String = "",
  val viewerUsername: String = "",
  val viewerDisplayName: String = "",
  val viewerAvatarUrl: String = "",
  @ServerTimestamp val viewedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class PresenceDoc(
  @DocumentId val id: String = "",
  val uid: String = "",
  val state: String = "offline",
  val lastActiveAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class AppNotificationDoc(
  @DocumentId val id: String = "",
  val recipientUid: String = "",
  val type: String = "story_like",
  val actorUid: String = "",
  val actorUsername: String = "",
  val actorDisplayName: String = "",
  val actorAvatarUrl: String = "",
  val storyId: String = "",
  val storyImageUrl: String = "",
  val commentText: String = "",
  val chatId: String = "",
  val targetDeviceId: String = "",
  val deviceModel: String = "",
  val osVersion: String = "",
  val locationLabel: String = "",
  val loginDecision: String = "",
  val loginDecidedAt: Timestamp? = null,
  val read: Boolean = false,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class DeviceSessionDoc(
  @DocumentId val id: String = "",
  val uid: String = "",
  val deviceId: String = "",
  val deviceModel: String = "",
  val osVersion: String = "",
  val locationLabel: String = "",
  val status: String = "active",
  val revokedByDeviceId: String = "",
  val revokedAt: Timestamp? = null,
  @ServerTimestamp val loginAt: Timestamp? = null,
  @ServerTimestamp val lastActiveAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

