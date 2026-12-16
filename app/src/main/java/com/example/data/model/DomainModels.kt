package com.example.data.model

import com.example.core.config.CatMood

import com.example.core.config.MioCopy

sealed interface UiState<out T> {
  data object Loading : UiState<Nothing>
  data class Success<T>(val data: T) : UiState<T>
  data class Error(val message: String) : UiState<Nothing>
}

enum class MessageStatus(val wire: String, val label: String) {
  SENDING("sending", MioCopy.STATUS_SENDING),
  SENT("sent", MioCopy.STATUS_SENT),
  DELIVERED("delivered", MioCopy.STATUS_DELIVERED),
  READ("read", MioCopy.STATUS_READ),
  FAILED("failed", MioCopy.STATUS_FAILED);

  companion object {
    fun fromWire(raw: String?): MessageStatus =
      entries.firstOrNull { it.wire == raw } ?: SENT
  }
}

enum class ChatRequestStatus(val wire: String) {
  PENDING("pending"),
  ACCEPTED("accepted"),
  DECLINED("declined");

  companion object {
    fun fromWire(raw: String?): ChatRequestStatus =
      entries.firstOrNull { it.wire == raw } ?: PENDING
  }
}

enum class MipStatus(val wire: String) {
  NONE("none"),
  PENDING("pending"),
  ACCEPTED("accepted"),
  DECLINED("declined"),
  UNLINKED("unlinked");

  companion object {
    fun fromWire(raw: String?): MipStatus =
      entries.firstOrNull { it.wire == raw } ?: NONE
  }
}

enum class ReportReason(val wire: String, val label: String) {
  HARASSMENT("harassment", "Harassment or unwanted pressure"),
  SPAM("spam", "Spam or unsolicited links"),
  NON_CONSENSUAL("non_consensual", "Non-consensual or harmful content"),
  IMPERSONATION("impersonation", "Impersonation"),
  OTHER("other", "Other safety concern"),
}

data class ReplyQuote(
  val messageId: String,
  val senderName: String,
  val snippet: String,
  val storyId: String? = null,
  val storyImageUrl: String? = null,
)

/**
 * Discriminated union for message content.
 * Phase 1 implements Text and Mood; later phases extend with Voice, Photo, etc.
 */
sealed interface MessageContent {
  data class Text(val body: String) : MessageContent
  data class Mood(val mood: CatMood, val caption: String) : MessageContent
  data class Voice(val filePath: String, val durationMs: Long) : MessageContent
}

data class ChatMessage(
  val id: String,
  val chatId: String,
  val senderUid: String,
  val recipientUid: String,
  val content: MessageContent,
  val replyQuote: ReplyQuote? = null,
  val status: MessageStatus = MessageStatus.SENT,
  val deletedForEveryone: Boolean = false,
  val reactions: Map<String, String> = emptyMap(),
  val timestampMs: Long,
)

data class PresenceStatus(
  val state: String = "offline",
  val lastActiveMs: Long = 0L,
) {
  val isOnline: Boolean get() = state == "online"
}

data class ChatThreadPreview(
  val chatId: String,
  val partnerUid: String,
  val partnerUsername: String,
  val partnerDisplayName: String,
  val partnerPublicKey: String,
  val status: ChatRequestStatus,
  val initiatorUid: String,
  val blockedByMe: Boolean,
  val blockedByPartner: Boolean,
  val partnerTyping: Boolean,
  val partnerOnline: Boolean = false,
  val partnerLastActiveMs: Long = 0L,
  val unreadCount: Int,
  val lastMessagePreview: String,
  val lastMessageSenderUid: String,
  val lastMessageStatus: MessageStatus?,
  val lastMessageTimeMs: Long,
  val partnerLastReadAtMs: Long = 0L,
  val partnerLastDeliveredMessageId: String = "",
  val partnerLastReadMessageId: String = "",
  val mipStatus: MipStatus,
  val mipSenderUid: String,
  val mipNoteDecrypted: String,
  val mipUpdatedTimeMs: Long,
) {
  val isBlockedAny: Boolean get() = blockedByMe || blockedByPartner
  val isMipActive: Boolean get() = mipStatus == MipStatus.ACCEPTED
}

enum class FriendConnectionStatus {
  NONE,
  REQUEST_SENT,
  REQUEST_RECEIVED,
  FRIENDS,
  BLOCKED,
}

data class MomentItem(
  val id: String,
  val authorUid: String,
  val authorUsername: String,
  val authorDisplayName: String,
  val authorAvatarUrl: String = "",
  val authorPhotoUrl: String = "",
  val imageUrl: String = "",
  val localImagePath: String = "",
  val storagePath: String = "",
  val caption: String = "",
  val createdAtMs: Long,
) {
  fun resolvedAuthorAvatarUrl(): String = authorAvatarUrl.ifBlank { authorPhotoUrl }
}

data class StoryItem(
  val id: String,
  val ownerUid: String,
  val ownerUsername: String,
  val ownerDisplayName: String,
  val ownerAvatarUrl: String = "",
  val imageUrl: String,
  val cloudinaryPublicId: String,
  val likes: List<String> = emptyList(),
  val createdAtMs: Long,
  val expiresAtMs: Long,
) {
  val likeCount: Int get() = likes.size
  fun hasLiked(uid: String): Boolean = uid.isNotBlank() && uid in likes
  fun isExpired(nowMs: Long = System.currentTimeMillis()): Boolean =
    expiresAtMs <= 0L || nowMs >= expiresAtMs
}

data class OwnerStoryGroup(
  val ownerUid: String,
  val ownerUsername: String,
  val ownerDisplayName: String,
  val ownerAvatarUrl: String = "",
  val stories: List<StoryItem>,
) {
  val latestStory: StoryItem? get() = stories.lastOrNull()
  val isOwn: Boolean get() = false
}

data class StoryViewRecord(
  val viewerUid: String,
  val viewerUsername: String,
  val viewerDisplayName: String,
  val viewerAvatarUrl: String = "",
  val viewedAtMs: Long,
)
