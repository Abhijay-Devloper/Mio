package com.example.data.local

import android.content.Context
import com.example.data.model.ChatRequestStatus
import com.example.data.model.ChatThreadPreview
import com.example.data.model.MessageStatus
import com.example.data.model.MipStatus
import com.example.data.model.OwnerStoryGroup
import com.example.data.model.StoryItem
import com.example.data.model.UserProfile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Lightweight local persistence for startup-critical user profile, chat previews,
 * story metadata, and partner avatar URLs so Mio opens immediately when offline
 * without waiting on remote Firestore queries.
 */
class OfflineSnapshotCache(private val context: Context) {

  private val cacheDir: File by lazy {
    File(context.applicationContext.filesDir, "offline_cache").apply { mkdirs() }
  }

  private fun safeUid(uid: String): String = uid.replace(Regex("[^a-zA-Z0-9_-]"), "_")

  private fun fileFor(uid: String, kind: String): File =
    File(cacheDir, "${safeUid(uid)}_$kind.json")

  @Synchronized
  fun loadUserProfile(uid: String): UserProfile? {
    if (uid.isBlank()) return null
    return runCatching {
      val file = fileFor(uid, "profile")
      if (!file.exists()) return null
      val obj = JSONObject(file.readText())
      val loadedUid = obj.optString("uid", uid)
      if (loadedUid != uid) return null
      UserProfile(
        id = obj.optString("id", uid),
        uid = loadedUid,
        username = obj.optString("username", ""),
        displayName = obj.optString("displayName", ""),
        bio = obj.optString("bio", ""),
        category = obj.optString("category", ""),
        avatarUrl = obj.optString("avatarUrl", ""),
        photoUrl = obj.optString("photoUrl", ""),
        bannerUrl = obj.optString("bannerUrl", ""),
        publicKey = obj.optString("publicKey", ""),
        ageConfirmed = obj.optBoolean("ageConfirmed", false),
        mipPartnerUid = obj.optString("mipPartnerUid", ""),
        mipChatId = obj.optString("mipChatId", ""),
        fcmToken = obj.optString("fcmToken", ""),
        notificationsEnabled = obj.optBoolean("notificationsEnabled", true),
        callNotificationsEnabled = obj.optBoolean("callNotificationsEnabled", true),
        muteAllUntilMs = obj.optLong("muteAllUntilMs", 0L),
        isPrivate = obj.optBoolean("isPrivate", false),
        saveToGalleryDefault = obj.optBoolean("saveToGalleryDefault", true),
        activeNowEnabled = obj.optBoolean("activeNowEnabled", true),
        lastActiveEnabled = obj.optBoolean("lastActiveEnabled", true),
        readReceiptsEnabled = obj.optBoolean("readReceiptsEnabled", true),
      )
    }.getOrNull()
  }

  @Synchronized
  fun saveUserProfile(profile: UserProfile) {
    if (profile.uid.isBlank()) return
    runCatching {
      val obj = JSONObject().apply {
        put("id", profile.id)
        put("uid", profile.uid)
        put("username", profile.username)
        put("displayName", profile.displayName)
        put("bio", profile.bio)
        put("category", profile.category)
        put("avatarUrl", profile.avatarUrl)
        put("photoUrl", profile.photoUrl)
        put("bannerUrl", profile.bannerUrl)
        put("publicKey", profile.publicKey)
        put("ageConfirmed", profile.ageConfirmed)
        put("mipPartnerUid", profile.mipPartnerUid)
        put("mipChatId", profile.mipChatId)
        put("fcmToken", profile.fcmToken)
        put("notificationsEnabled", profile.notificationsEnabled)
        put("callNotificationsEnabled", profile.callNotificationsEnabled)
        put("muteAllUntilMs", profile.muteAllUntilMs)
        put("isPrivate", profile.isPrivate)
        put("saveToGalleryDefault", profile.saveToGalleryDefault)
        put("activeNowEnabled", profile.activeNowEnabled)
        put("lastActiveEnabled", profile.lastActiveEnabled)
        put("readReceiptsEnabled", profile.readReceiptsEnabled)
      }
      writeAtomic(fileFor(profile.uid, "profile"), obj.toString())
    }
  }

  @Synchronized
  fun loadChats(uid: String): List<ChatThreadPreview> {
    if (uid.isBlank()) return emptyList()
    return runCatching {
      val file = fileFor(uid, "chats")
      if (!file.exists()) return emptyList()
      val arr = JSONArray(file.readText())
      buildList(arr.length()) {
        for (i in 0 until arr.length()) {
          val o = arr.optJSONObject(i) ?: continue
          val statusWire = o.optString("lastMessageStatus", "")
          add(
            ChatThreadPreview(
              chatId = o.optString("chatId", ""),
              partnerUid = o.optString("partnerUid", ""),
              partnerUsername = o.optString("partnerUsername", ""),
              partnerDisplayName = o.optString("partnerDisplayName", ""),
              partnerPublicKey = o.optString("partnerPublicKey", ""),
              status = ChatRequestStatus.fromWire(o.optString("status", "pending")),
              initiatorUid = o.optString("initiatorUid", ""),
              blockedByMe = o.optBoolean("blockedByMe", false),
              blockedByPartner = o.optBoolean("blockedByPartner", false),
              partnerTyping = false,
              partnerOnline = false,
              partnerLastActiveMs = o.optLong("partnerLastActiveMs", 0L),
              unreadCount = o.optInt("unreadCount", 0),
              lastMessagePreview = o.optString("lastMessagePreview", ""),
              lastMessageSenderUid = o.optString("lastMessageSenderUid", ""),
              lastMessageStatus = statusWire.takeIf { it.isNotBlank() }?.let { MessageStatus.fromWire(it) },
              lastMessageTimeMs = o.optLong("lastMessageTimeMs", 0L),
              partnerLastReadAtMs = o.optLong("partnerLastReadAtMs", 0L),
              partnerLastDeliveredMessageId = o.optString("partnerLastDeliveredMessageId", ""),
              partnerLastReadMessageId = o.optString("partnerLastReadMessageId", ""),
              mipStatus = MipStatus.fromWire(o.optString("mipStatus", "none")),
              mipSenderUid = o.optString("mipSenderUid", ""),
              mipNoteDecrypted = o.optString("mipNoteDecrypted", ""),
              mipUpdatedTimeMs = o.optLong("mipUpdatedTimeMs", 0L),
            )
          )
        }
      }
    }.getOrDefault(emptyList())
  }

  @Synchronized
  fun loadChat(uid: String, chatId: String): ChatThreadPreview? {
    if (uid.isBlank() || chatId.isBlank()) return null
    return loadChats(uid).firstOrNull { it.chatId == chatId }
  }

  @Synchronized
  fun saveChats(uid: String, chats: List<ChatThreadPreview>) {
    if (uid.isBlank()) return
    runCatching {
      val arr = JSONArray()
      for (chat in chats) {
        arr.put(
          JSONObject().apply {
            put("chatId", chat.chatId)
            put("partnerUid", chat.partnerUid)
            put("partnerUsername", chat.partnerUsername)
            put("partnerDisplayName", chat.partnerDisplayName)
            put("partnerPublicKey", chat.partnerPublicKey)
            put("status", chat.status.wire)
            put("initiatorUid", chat.initiatorUid)
            put("blockedByMe", chat.blockedByMe)
            put("blockedByPartner", chat.blockedByPartner)
            put("partnerLastActiveMs", chat.partnerLastActiveMs)
            put("unreadCount", chat.unreadCount)
            put("lastMessagePreview", chat.lastMessagePreview)
            put("lastMessageSenderUid", chat.lastMessageSenderUid)
            put("lastMessageStatus", chat.lastMessageStatus?.wire ?: "")
            put("lastMessageTimeMs", chat.lastMessageTimeMs)
            put("partnerLastReadAtMs", chat.partnerLastReadAtMs)
            put("partnerLastDeliveredMessageId", chat.partnerLastDeliveredMessageId)
            put("partnerLastReadMessageId", chat.partnerLastReadMessageId)
            put("mipStatus", chat.mipStatus.wire)
            put("mipSenderUid", chat.mipSenderUid)
            put("mipNoteDecrypted", chat.mipNoteDecrypted)
            put("mipUpdatedTimeMs", chat.mipUpdatedTimeMs)
          }
        )
      }
      writeAtomic(fileFor(uid, "chats"), arr.toString())
    }
  }

  @Synchronized
  fun loadStories(uid: String, nowMs: Long = System.currentTimeMillis()): List<OwnerStoryGroup> {
    if (uid.isBlank()) return emptyList()
    return runCatching {
      val file = fileFor(uid, "stories")
      if (!file.exists()) return emptyList()
      val arr = JSONArray(file.readText())
      buildList(arr.length()) {
        for (i in 0 until arr.length()) {
          val g = arr.optJSONObject(i) ?: continue
          val storiesArr = g.optJSONArray("stories") ?: JSONArray()
          val stories = buildList(storiesArr.length()) {
            for (j in 0 until storiesArr.length()) {
              val s = storiesArr.optJSONObject(j) ?: continue
              val likesArr = s.optJSONArray("likes") ?: JSONArray()
              val likes = buildList(likesArr.length()) {
                for (k in 0 until likesArr.length()) {
                  val l = likesArr.optString(k, "")
                  if (l.isNotBlank()) add(l)
                }
              }
              val item = StoryItem(
                id = s.optString("id", ""),
                ownerUid = s.optString("ownerUid", ""),
                ownerUsername = s.optString("ownerUsername", ""),
                ownerDisplayName = s.optString("ownerDisplayName", ""),
                ownerAvatarUrl = s.optString("ownerAvatarUrl", ""),
                imageUrl = s.optString("imageUrl", ""),
                cloudinaryPublicId = s.optString("cloudinaryPublicId", ""),
                likes = likes,
                createdAtMs = s.optLong("createdAtMs", 0L),
                expiresAtMs = s.optLong("expiresAtMs", 0L),
              )
              if (item.id.isNotBlank() && !item.isExpired(nowMs)) {
                add(item)
              }
            }
          }
          if (stories.isNotEmpty()) {
            add(
              OwnerStoryGroup(
                ownerUid = g.optString("ownerUid", ""),
                ownerUsername = g.optString("ownerUsername", ""),
                ownerDisplayName = g.optString("ownerDisplayName", ""),
                ownerAvatarUrl = g.optString("ownerAvatarUrl", ""),
                stories = stories,
              )
            )
          }
        }
      }
    }.getOrDefault(emptyList())
  }

  @Synchronized
  fun saveStories(uid: String, groups: List<OwnerStoryGroup>) {
    if (uid.isBlank()) return
    runCatching {
      val arr = JSONArray()
      for (group in groups) {
        val storiesArr = JSONArray()
        for (story in group.stories) {
          storiesArr.put(
            JSONObject().apply {
              put("id", story.id)
              put("ownerUid", story.ownerUid)
              put("ownerUsername", story.ownerUsername)
              put("ownerDisplayName", story.ownerDisplayName)
              put("ownerAvatarUrl", story.ownerAvatarUrl)
              put("imageUrl", story.imageUrl)
              put("cloudinaryPublicId", story.cloudinaryPublicId)
              put("likes", JSONArray(story.likes))
              put("createdAtMs", story.createdAtMs)
              put("expiresAtMs", story.expiresAtMs)
            }
          )
        }
        arr.put(
          JSONObject().apply {
            put("ownerUid", group.ownerUid)
            put("ownerUsername", group.ownerUsername)
            put("ownerDisplayName", group.ownerDisplayName)
            put("ownerAvatarUrl", group.ownerAvatarUrl)
            put("stories", storiesArr)
          }
        )
      }
      writeAtomic(fileFor(uid, "stories"), arr.toString())
    }
  }

  @Synchronized
  fun loadAvatarUrls(uid: String): Map<String, String> {
    if (uid.isBlank()) return emptyMap()
    return runCatching {
      val file = fileFor(uid, "avatars")
      if (!file.exists()) return emptyMap()
      val obj = JSONObject(file.readText())
      val result = linkedMapOf<String, String>()
      val keys = obj.keys()
      while (keys.hasNext()) {
        val k = keys.next()
        val v = obj.optString(k, "")
        if (k.isNotBlank()) {
          result[k] = v
        }
      }
      result
    }.getOrDefault(emptyMap())
  }

  @Synchronized
  fun saveAvatarUrls(uid: String, avatars: Map<String, String>) {
    if (uid.isBlank()) return
    runCatching {
      val obj = JSONObject()
      for ((k, v) in avatars) {
        if (k.isNotBlank()) {
          obj.put(k, v)
        }
      }
      writeAtomic(fileFor(uid, "avatars"), obj.toString())
    }
  }

  @Synchronized
  fun clearUser(uid: String) {
    if (uid.isBlank()) return
    runCatching { fileFor(uid, "profile").delete() }
    runCatching { fileFor(uid, "chats").delete() }
    runCatching { fileFor(uid, "stories").delete() }
    runCatching { fileFor(uid, "avatars").delete() }
  }

  private fun writeAtomic(target: File, content: String) {
    target.parentFile?.mkdirs()
    val tmp = File(target.parentFile, "${target.name}.tmp")
    tmp.writeText(content)
    if (!tmp.renameTo(target)) {
      target.writeText(content)
      tmp.delete()
    }
  }
}
