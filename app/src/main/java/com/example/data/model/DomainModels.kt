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
  val editedAtMs: Long = 0L,
) {
  val isEdited: Boolean get() = editedAtMs > 0L
}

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

enum class ChatMuteDuration(val label: String, val durationMs: Long) {
  EIGHT_HOURS(MioCopy.CHAT_MUTE_8_HOURS, com.example.core.config.MioConstants.MUTE_8_HOURS_MS),
  ONE_WEEK(MioCopy.CHAT_MUTE_1_WEEK, com.example.core.config.MioConstants.MUTE_1_WEEK_MS),
  ALWAYS(MioCopy.CHAT_MUTE_ALWAYS, com.example.core.config.MioConstants.MUTE_FOREVER_MS);

  fun computeUntilMs(nowMs: Long = System.currentTimeMillis()): Long =
    if (durationMs == Long.MAX_VALUE) Long.MAX_VALUE else nowMs + durationMs
}

enum class ChatReminderPreset(val label: String, val offsetMs: Long) {
  ONE_HOUR(MioCopy.CHAT_REMINDER_1_HOUR, com.example.core.config.MioConstants.REMINDER_1_HOUR_MS),
  THREE_HOURS(MioCopy.CHAT_REMINDER_3_HOURS, com.example.core.config.MioConstants.REMINDER_3_HOURS_MS),
  TOMORROW(MioCopy.CHAT_REMINDER_TOMORROW, com.example.core.config.MioConstants.REMINDER_TOMORROW_MS);

  fun computeAtMs(nowMs: Long = System.currentTimeMillis()): Long = nowMs + offsetMs
}

data class ChatListThreadMeta(
  val isPinned: Boolean = false,
  val isMarkedUnread: Boolean = false,
  val messagesMutedUntilMs: Long = 0L,
  val callsMutedUntilMs: Long = 0L,
  val reminderAtMs: Long = 0L,
) {
  fun areMessagesMuted(nowMs: Long = System.currentTimeMillis()): Boolean =
    messagesMutedUntilMs == Long.MAX_VALUE || messagesMutedUntilMs > nowMs

  fun areCallsMuted(nowMs: Long = System.currentTimeMillis()): Boolean =
    callsMutedUntilMs == Long.MAX_VALUE || callsMutedUntilMs > nowMs

  fun hasActiveReminder(nowMs: Long = System.currentTimeMillis()): Boolean =
    reminderAtMs > 0L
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

enum class AppNotificationType(val wire: String) {
  STORY_LIKE("story_like"),
  STORY_COMMENT("story_comment"),
  NEW_DEVICE_LOGIN("new_device_login");

  companion object {
    fun fromWire(raw: String?): AppNotificationType? =
      entries.firstOrNull { it.wire == raw }
  }
}

enum class LoginAlertDecision(val wire: String) {
  PENDING("pending"),
  OKAY("okay"),
  LOGGED_OUT("logged_out");

  companion object {
    fun fromWire(raw: String?): LoginAlertDecision =
      entries.firstOrNull { it.wire == raw } ?: PENDING
  }
}

data class AppNotificationItem(
  val id: String,
  val recipientUid: String,
  val type: AppNotificationType,
  val actorUid: String,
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
  val loginDecision: LoginAlertDecision = LoginAlertDecision.PENDING,
  val loginDecidedAtMs: Long = 0L,
  val read: Boolean = false,
  val createdAtMs: Long = 0L,
) {
  /**
   * True when the user clicked "Okay" and the 1-hour reopen window is still open.
   */
  fun canReopenLoginDecision(nowMs: Long): Boolean {
    if (type != AppNotificationType.NEW_DEVICE_LOGIN) return false
    if (loginDecision != LoginAlertDecision.OKAY) return false
    if (loginDecidedAtMs <= 0L) return false
    val elapsed = nowMs - loginDecidedAtMs
    return elapsed in 0L..com.example.core.config.MioConstants.LOGIN_ALERT_REOPEN_WINDOW_MS
  }

  /**
   * Remaining milliseconds in the 1-hour reopen window after clicking "Okay".
   */
  fun remainingReopenMs(nowMs: Long): Long {
    if (!canReopenLoginDecision(nowMs)) return 0L
    return (com.example.core.config.MioConstants.LOGIN_ALERT_REOPEN_WINDOW_MS - (nowMs - loginDecidedAtMs))
      .coerceAtLeast(0L)
  }

  fun isActionableLoginAlert(currentDeviceId: String): Boolean {
    return type == AppNotificationType.NEW_DEVICE_LOGIN &&
      targetDeviceId.isNotBlank() &&
      targetDeviceId != currentDeviceId
  }

  fun isUnreadForBadge(currentDeviceId: String): Boolean {
    return when (type) {
      AppNotificationType.NEW_DEVICE_LOGIN ->
        isActionableLoginAlert(currentDeviceId) &&
          loginDecision == LoginAlertDecision.PENDING
      AppNotificationType.STORY_LIKE,
      AppNotificationType.STORY_COMMENT -> !read
    }
  }
}

data class DeviceSessionItem(
  val deviceId: String,
  val deviceModel: String,
  val osVersion: String,
  val locationLabel: String,
  val status: String,
  val loginAtMs: Long,
  val lastActiveAtMs: Long,
)

