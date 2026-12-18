package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.json.JSONObject

import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.example.core.config.MioConstants
import org.json.JSONArray

private val Context.settingsDataStore by preferencesDataStore(name = "mio_user_settings")

data class MioUserSettings(
  val hapticsEnabled: Boolean = true,
  val soundsEnabled: Boolean = true,
  val showOnlineStatus: Boolean = true,
  val chatWallpaperPath: String? = null,
  val keepSignedIn: Boolean = true,
  // Account
  val bio: String = "",
  val profilePhotoPath: String? = null,
  val profileBannerPath: String? = null,
  // Privacy
  val lastActiveEnabled: Boolean = true,
  val activeNowEnabled: Boolean = true,
  val readReceiptsEnabled: Boolean = true,
  val typingIndicatorEnabled: Boolean = true,
  val whoCanMessageMe: String = "accepted", // "everyone" or "accepted"
  val restrictedUsernames: Set<String> = emptySet(),
  // Chats
  val disappearingTimer: String = "off", // "off", "24h", "7d", "30d"
  val scheduledMessagesEnabled: Boolean = true,
  val mediaAutoDownload: String = "wifi_and_cellular", // "wifi_and_cellular", "wifi_only", "never"
  // Calls
  val whoCanCallMe: String = "accepted", // "accepted", "nobody", "mip_only"
  val callDataSaverEnabled: Boolean = false,
  val callRingtone: String = "romantic_chime", // "romantic_chime", "gentle_melody", "soft_purr", "system_default"
  // MIP & Cats
  val mipNotificationSounds: Boolean = true,
  val mipRingtoneSounds: Boolean = true,
  val mipHelloTune: Boolean = true,
  // Security
  val appLockEnabled: Boolean = false,
  val appLockType: String = "biometric", // "biometric" or "pin"
  val appLockPin: String = "",
  // Notifications
  val notificationsEnabled: Boolean = true,
  val callNotificationsEnabled: Boolean = true,
  val pendingFcmToken: String = "",
  // Stories
  val saveToGalleryDefault: Boolean = true,
  // Quick reaction pill favorites (6 customizable emojis)
  val favoriteReactionEmojis: List<String> = MioConstants.DEFAULT_REACTION_PILL_EMOJIS,
)

interface UserSettingsStore {
  val settings: Flow<MioUserSettings>
  fun observeClearedChatTimestamps(uid: String): Flow<Map<String, Long>> = flowOf(emptyMap())
  suspend fun getChatClearedAt(uid: String, chatId: String): Long = 0L
  suspend fun setChatClearedAt(uid: String, chatId: String, timestampMs: Long) {}
  suspend fun advanceChatClearedAt(uid: String, chatId: String, minTimestampMs: Long) {}
  suspend fun setFavoriteReactionEmojis(emojis: List<String>) {}
  fun observePinnedChatIds(uid: String): Flow<Set<String>> = flowOf(emptySet())
  suspend fun togglePinnedChat(uid: String, chatId: String): Boolean = false
  fun observeManualUnreadChatIds(uid: String): Flow<Set<String>> = flowOf(emptySet())
  suspend fun setManualUnreadChat(uid: String, chatId: String, unread: Boolean) {}
  fun observeMutedMessagesMap(uid: String): Flow<Map<String, Long>> = flowOf(emptyMap())
  suspend fun setChatMessagesMutedUntil(uid: String, chatId: String, untilMs: Long) {}
  fun observeMutedCallsMap(uid: String): Flow<Map<String, Long>> = flowOf(emptyMap())
  suspend fun setChatCallsMutedUntil(uid: String, chatId: String, untilMs: Long) {}
  fun observeChatRemindersMap(uid: String): Flow<Map<String, Long>> = flowOf(emptyMap())
  suspend fun setChatReminderAt(uid: String, chatId: String, atMs: Long) {}
}

class MioPreferences(private val context: Context) : UserSettingsStore {
  private val hapticsKey = booleanPreferencesKey("haptics_enabled")
  private val soundsKey = booleanPreferencesKey("sounds_enabled")
  private val showOnlineStatusKey = booleanPreferencesKey("show_online_status")
  private val chatWallpaperPathKey = stringPreferencesKey("chat_wallpaper_path")
  private val keepSignedInKey = booleanPreferencesKey("keep_signed_in")

  private val bioKey = stringPreferencesKey("user_bio")
  private val profilePhotoPathKey = stringPreferencesKey("profile_photo_path")
  private val profileBannerPathKey = stringPreferencesKey("profile_banner_path")
  private val lastActiveKey = booleanPreferencesKey("privacy_last_active")
  private val activeNowKey = booleanPreferencesKey("privacy_active_now")
  private val readReceiptsKey = booleanPreferencesKey("privacy_read_receipts")
  private val typingIndicatorKey = booleanPreferencesKey("privacy_typing_indicator")
  private val whoCanMessageMeKey = stringPreferencesKey("privacy_who_can_message")
  private val restrictedUsernamesKey = stringSetPreferencesKey("privacy_restricted_usernames")

  private val disappearingTimerKey = stringPreferencesKey("chats_disappearing_timer")
  private val scheduledMessagesKey = booleanPreferencesKey("chats_scheduled_messages")
  private val mediaAutoDownloadKey = stringPreferencesKey("chats_media_auto_download")

  private val whoCanCallMeKey = stringPreferencesKey("calls_who_can_call")
  private val callDataSaverKey = booleanPreferencesKey("calls_data_saver")
  private val callRingtoneKey = stringPreferencesKey("calls_ringtone")

  private val mipNotifSoundsKey = booleanPreferencesKey("mip_notif_sounds")
  private val mipRingtoneKey = booleanPreferencesKey("mip_ringtone_sounds")
  private val mipHelloTuneKey = booleanPreferencesKey("mip_hello_tune")

  private val appLockEnabledKey = booleanPreferencesKey("sec_app_lock_enabled")
  private val appLockTypeKey = stringPreferencesKey("sec_app_lock_type")
  private val appLockPinKey = stringPreferencesKey("sec_app_lock_pin")

  private val notificationsEnabledKey = booleanPreferencesKey("notif_enabled")
  private val callNotificationsEnabledKey = booleanPreferencesKey("notif_calls_enabled")
  private val pendingFcmTokenKey = stringPreferencesKey("notif_pending_fcm_token")
  private val saveToGalleryDefaultKey = booleanPreferencesKey("stories_save_to_gallery_default")
  private val favoriteReactionsKey = stringPreferencesKey("chat_favorite_reaction_emojis")
  private val deviceIdKey = stringPreferencesKey("device_install_id")

  private fun clearedChatsKey(uid: String) = stringPreferencesKey("chat_cleared_map_$uid")
  private fun pinnedChatsKey(uid: String) = stringSetPreferencesKey("chat_pinned_ids_$uid")
  private fun manualUnreadChatsKey(uid: String) = stringSetPreferencesKey("chat_manual_unread_ids_$uid")
  private fun mutedMessagesKey(uid: String) = stringPreferencesKey("chat_muted_messages_map_$uid")
  private fun mutedCallsKey(uid: String) = stringPreferencesKey("chat_muted_calls_map_$uid")
  private fun chatRemindersKey(uid: String) = stringPreferencesKey("chat_reminders_map_$uid")

  override val settings: Flow<MioUserSettings> = context.settingsDataStore.data.map { prefs ->
    MioUserSettings(
      hapticsEnabled = prefs[hapticsKey] ?: true,
      soundsEnabled = prefs[soundsKey] ?: true,
      showOnlineStatus = prefs[showOnlineStatusKey] ?: true,
      chatWallpaperPath = prefs[chatWallpaperPathKey],
      keepSignedIn = prefs[keepSignedInKey] ?: true,
      bio = prefs[bioKey] ?: "",
      profilePhotoPath = prefs[profilePhotoPathKey],
      profileBannerPath = prefs[profileBannerPathKey],
      lastActiveEnabled = prefs[lastActiveKey] ?: true,
      activeNowEnabled = prefs[activeNowKey] ?: true,
      readReceiptsEnabled = prefs[readReceiptsKey] ?: true,
      typingIndicatorEnabled = prefs[typingIndicatorKey] ?: true,
      whoCanMessageMe = prefs[whoCanMessageMeKey] ?: "accepted",
      restrictedUsernames = prefs[restrictedUsernamesKey] ?: emptySet(),
      disappearingTimer = prefs[disappearingTimerKey] ?: "off",
      scheduledMessagesEnabled = prefs[scheduledMessagesKey] ?: true,
      mediaAutoDownload = prefs[mediaAutoDownloadKey] ?: "wifi_and_cellular",
      whoCanCallMe = prefs[whoCanCallMeKey] ?: "accepted",
      callDataSaverEnabled = prefs[callDataSaverKey] ?: false,
      callRingtone = prefs[callRingtoneKey] ?: "romantic_chime",
      mipNotificationSounds = prefs[mipNotifSoundsKey] ?: true,
      mipRingtoneSounds = prefs[mipRingtoneKey] ?: true,
      mipHelloTune = prefs[mipHelloTuneKey] ?: true,
      appLockEnabled = prefs[appLockEnabledKey] ?: false,
      appLockType = prefs[appLockTypeKey] ?: "biometric",
      appLockPin = prefs[appLockPinKey] ?: "",
      notificationsEnabled = prefs[notificationsEnabledKey] ?: true,
      callNotificationsEnabled = prefs[callNotificationsEnabledKey] ?: true,
      pendingFcmToken = prefs[pendingFcmTokenKey] ?: "",
      saveToGalleryDefault = prefs[saveToGalleryDefaultKey] ?: true,
      favoriteReactionEmojis = decodeFavoriteEmojis(prefs[favoriteReactionsKey]),
    )
  }

  private fun decodeFavoriteEmojis(raw: String?): List<String> {
    if (raw.isNullOrBlank()) return MioConstants.DEFAULT_REACTION_PILL_EMOJIS
    return try {
      val arr = JSONArray(raw)
      val list = buildList {
        for (i in 0 until arr.length()) {
          val item = arr.optString(i).trim()
          if (item.isNotEmpty()) add(item)
        }
      }
      if (list.size == MioConstants.DEFAULT_REACTION_PILL_EMOJIS.size) {
        list
      } else {
        MioConstants.DEFAULT_REACTION_PILL_EMOJIS
      }
    } catch (_: Exception) {
      MioConstants.DEFAULT_REACTION_PILL_EMOJIS
    }
  }

  override fun observeClearedChatTimestamps(uid: String): Flow<Map<String, Long>> {
    if (uid.isBlank()) return flowOf(emptyMap())
    val key = clearedChatsKey(uid)
    return context.settingsDataStore.data.map { prefs ->
      val raw = prefs[key] ?: return@map emptyMap()
      try {
        val obj = JSONObject(raw)
        val result = mutableMapOf<String, Long>()
        val keys = obj.keys()
        while (keys.hasNext()) {
          val k = keys.next()
          val v = obj.optLong(k, 0L)
          if (v > 0L) result[k] = v
        }
        result
      } catch (_: Exception) {
        emptyMap()
      }
    }
  }

  override suspend fun getChatClearedAt(uid: String, chatId: String): Long {
    if (uid.isBlank() || chatId.isBlank()) return 0L
    return observeClearedChatTimestamps(uid).first()[chatId] ?: 0L
  }

  override suspend fun setChatClearedAt(uid: String, chatId: String, timestampMs: Long) {
    if (uid.isBlank() || chatId.isBlank()) return
    val key = clearedChatsKey(uid)
    context.settingsDataStore.edit { prefs ->
      val obj = try {
        prefs[key]?.let { JSONObject(it) } ?: JSONObject()
      } catch (_: Exception) {
        JSONObject()
      }
      if (timestampMs <= 0L) {
        obj.remove(chatId)
      } else {
        obj.put(chatId, timestampMs)
      }
      if (obj.length() == 0) {
        prefs.remove(key)
      } else {
        prefs[key] = obj.toString()
      }
    }
  }

  override suspend fun advanceChatClearedAt(uid: String, chatId: String, minTimestampMs: Long) {
    if (uid.isBlank() || chatId.isBlank()) return
    val key = clearedChatsKey(uid)
    context.settingsDataStore.edit { prefs ->
      val obj = try {
        prefs[key]?.let { JSONObject(it) } ?: JSONObject()
      } catch (_: Exception) {
        JSONObject()
      }
      val existing = obj.optLong(chatId, 0L)
      val next = maxOf(existing, minTimestampMs, 1L)
      obj.put(chatId, next)
      prefs[key] = obj.toString()
    }
  }

  private fun observeLongMap(key: androidx.datastore.preferences.core.Preferences.Key<String>): Flow<Map<String, Long>> =
    context.settingsDataStore.data.map { prefs ->
      val raw = prefs[key] ?: return@map emptyMap()
      try {
        val obj = JSONObject(raw)
        val result = mutableMapOf<String, Long>()
        val keys = obj.keys()
        while (keys.hasNext()) {
          val k = keys.next()
          val v = obj.optLong(k, 0L)
          if (v > 0L) result[k] = v
        }
        result
      } catch (_: Exception) {
        emptyMap()
      }
    }

  private suspend fun updateLongMap(
    key: androidx.datastore.preferences.core.Preferences.Key<String>,
    entryKey: String,
    value: Long,
  ) {
    context.settingsDataStore.edit { prefs ->
      val obj = try {
        prefs[key]?.let { JSONObject(it) } ?: JSONObject()
      } catch (_: Exception) {
        JSONObject()
      }
      if (value <= 0L) {
        obj.remove(entryKey)
      } else {
        obj.put(entryKey, value)
      }
      if (obj.length() == 0) {
        prefs.remove(key)
      } else {
        prefs[key] = obj.toString()
      }
    }
  }

  override fun observePinnedChatIds(uid: String): Flow<Set<String>> {
    if (uid.isBlank()) return flowOf(emptySet())
    val key = pinnedChatsKey(uid)
    return context.settingsDataStore.data.map { prefs -> prefs[key] ?: emptySet() }
  }

  override suspend fun togglePinnedChat(uid: String, chatId: String): Boolean {
    if (uid.isBlank() || chatId.isBlank()) return false
    val key = pinnedChatsKey(uid)
    var nowPinned = false
    context.settingsDataStore.edit { prefs ->
      val current = prefs[key] ?: emptySet()
      if (chatId in current) {
        prefs[key] = current - chatId
        nowPinned = false
      } else {
        prefs[key] = current + chatId
        nowPinned = true
      }
    }
    return nowPinned
  }

  override fun observeManualUnreadChatIds(uid: String): Flow<Set<String>> {
    if (uid.isBlank()) return flowOf(emptySet())
    val key = manualUnreadChatsKey(uid)
    return context.settingsDataStore.data.map { prefs -> prefs[key] ?: emptySet() }
  }

  override suspend fun setManualUnreadChat(uid: String, chatId: String, unread: Boolean) {
    if (uid.isBlank() || chatId.isBlank()) return
    val key = manualUnreadChatsKey(uid)
    context.settingsDataStore.edit { prefs ->
      val current = prefs[key] ?: emptySet()
      val updated = if (unread) current + chatId else current - chatId
      if (updated.isEmpty()) prefs.remove(key) else prefs[key] = updated
    }
  }

  override fun observeMutedMessagesMap(uid: String): Flow<Map<String, Long>> {
    if (uid.isBlank()) return flowOf(emptyMap())
    return observeLongMap(mutedMessagesKey(uid))
  }

  override suspend fun setChatMessagesMutedUntil(uid: String, chatId: String, untilMs: Long) {
    if (uid.isBlank() || chatId.isBlank()) return
    updateLongMap(mutedMessagesKey(uid), chatId, untilMs)
  }

  override fun observeMutedCallsMap(uid: String): Flow<Map<String, Long>> {
    if (uid.isBlank()) return flowOf(emptyMap())
    return observeLongMap(mutedCallsKey(uid))
  }

  override suspend fun setChatCallsMutedUntil(uid: String, chatId: String, untilMs: Long) {
    if (uid.isBlank() || chatId.isBlank()) return
    updateLongMap(mutedCallsKey(uid), chatId, untilMs)
  }

  override fun observeChatRemindersMap(uid: String): Flow<Map<String, Long>> {
    if (uid.isBlank()) return flowOf(emptyMap())
    return observeLongMap(chatRemindersKey(uid))
  }

  override suspend fun setChatReminderAt(uid: String, chatId: String, atMs: Long) {
    if (uid.isBlank() || chatId.isBlank()) return
    updateLongMap(chatRemindersKey(uid), chatId, atMs)
  }

  suspend fun setHapticsEnabled(enabled: Boolean) {
    context.settingsDataStore.edit { it[hapticsKey] = enabled }
  }

  suspend fun setSoundsEnabled(enabled: Boolean) {
    context.settingsDataStore.edit { it[soundsKey] = enabled }
  }

  suspend fun setShowOnlineStatus(enabled: Boolean) {
    context.settingsDataStore.edit { it[showOnlineStatusKey] = enabled }
  }

  suspend fun setChatWallpaperPath(path: String?) {
    context.settingsDataStore.edit { prefs ->
      if (path.isNullOrBlank()) {
        prefs.remove(chatWallpaperPathKey)
      } else {
        prefs[chatWallpaperPathKey] = path
      }
    }
  }

  suspend fun setKeepSignedIn(enabled: Boolean) {
    context.settingsDataStore.edit { it[keepSignedInKey] = enabled }
  }

  suspend fun setBio(bio: String) {
    context.settingsDataStore.edit { it[bioKey] = bio }
  }

  suspend fun setProfilePhotoPath(path: String?) {
    context.settingsDataStore.edit { prefs ->
      if (path.isNullOrBlank()) prefs.remove(profilePhotoPathKey) else prefs[profilePhotoPathKey] = path
    }
  }

  suspend fun setProfileBannerPath(path: String?) {
    context.settingsDataStore.edit { prefs ->
      if (path.isNullOrBlank()) prefs.remove(profileBannerPathKey) else prefs[profileBannerPathKey] = path
    }
  }

  suspend fun setLastActiveEnabled(enabled: Boolean) {
    context.settingsDataStore.edit { it[lastActiveKey] = enabled }
  }

  suspend fun setActiveNowEnabled(enabled: Boolean) {
    context.settingsDataStore.edit { it[activeNowKey] = enabled }
  }

  suspend fun setReadReceiptsEnabled(enabled: Boolean) {
    context.settingsDataStore.edit { it[readReceiptsKey] = enabled }
  }

  suspend fun setTypingIndicatorEnabled(enabled: Boolean) {
    context.settingsDataStore.edit { it[typingIndicatorKey] = enabled }
  }

  suspend fun setWhoCanMessageMe(value: String) {
    context.settingsDataStore.edit { it[whoCanMessageMeKey] = value }
  }

  suspend fun setRestrictedUsernames(set: Set<String>) {
    context.settingsDataStore.edit { it[restrictedUsernamesKey] = set }
  }

  suspend fun toggleRestrictedUsername(username: String) {
    context.settingsDataStore.edit { prefs ->
      val current = prefs[restrictedUsernamesKey] ?: emptySet()
      val updated = if (username in current) current - username else current + username
      prefs[restrictedUsernamesKey] = updated
    }
  }

  suspend fun setDisappearingTimer(timer: String) {
    context.settingsDataStore.edit { it[disappearingTimerKey] = timer }
  }

  suspend fun setScheduledMessagesEnabled(enabled: Boolean) {
    context.settingsDataStore.edit { it[scheduledMessagesKey] = enabled }
  }

  suspend fun setMediaAutoDownload(mode: String) {
    context.settingsDataStore.edit { it[mediaAutoDownloadKey] = mode }
  }

  suspend fun setWhoCanCallMe(mode: String) {
    context.settingsDataStore.edit { it[whoCanCallMeKey] = mode }
  }

  suspend fun setCallDataSaverEnabled(enabled: Boolean) {
    context.settingsDataStore.edit { it[callDataSaverKey] = enabled }
  }

  suspend fun setCallRingtone(ringtone: String) {
    context.settingsDataStore.edit { it[callRingtoneKey] = ringtone }
  }

  suspend fun setMipNotificationSounds(enabled: Boolean) {
    context.settingsDataStore.edit { it[mipNotifSoundsKey] = enabled }
  }

  suspend fun setMipRingtoneSounds(enabled: Boolean) {
    context.settingsDataStore.edit { it[mipRingtoneKey] = enabled }
  }

  suspend fun setMipHelloTune(enabled: Boolean) {
    context.settingsDataStore.edit { it[mipHelloTuneKey] = enabled }
  }

  suspend fun setAppLockEnabled(enabled: Boolean) {
    context.settingsDataStore.edit { it[appLockEnabledKey] = enabled }
  }

  suspend fun setAppLockType(type: String) {
    context.settingsDataStore.edit { it[appLockTypeKey] = type }
  }

  suspend fun setAppLockPin(pin: String) {
    context.settingsDataStore.edit { it[appLockPinKey] = pin }
  }

  suspend fun setNotificationsEnabled(enabled: Boolean) {
    context.settingsDataStore.edit { it[notificationsEnabledKey] = enabled }
  }

  suspend fun setCallNotificationsEnabled(enabled: Boolean) {
    context.settingsDataStore.edit { it[callNotificationsEnabledKey] = enabled }
  }

  suspend fun setPendingFcmToken(token: String) {
    context.settingsDataStore.edit { prefs ->
      val clean = token.trim()
      if (clean.isEmpty()) prefs.remove(pendingFcmTokenKey) else prefs[pendingFcmTokenKey] = clean
    }
  }

  suspend fun setSaveToGalleryDefault(enabled: Boolean) {
    context.settingsDataStore.edit { it[saveToGalleryDefaultKey] = enabled }
  }

  override suspend fun setFavoriteReactionEmojis(emojis: List<String>) {
    val sanitized = emojis.map { it.trim() }.filter { it.isNotEmpty() }.take(6)
    if (sanitized.size != 6) return
    val arr = JSONArray().apply { sanitized.forEach { put(it) } }
    context.settingsDataStore.edit { it[favoriteReactionsKey] = arr.toString() }
  }

  suspend fun getOrCreateDeviceId(): String {
    val existing = context.settingsDataStore.data.first()[deviceIdKey]
    if (!existing.isNullOrBlank() && MioConstants.SAFE_ID_REGEX.matches(existing)) {
      return existing
    }
    val generated = "dev_" + java.util.UUID.randomUUID().toString().replace("-", "").take(24)
    context.settingsDataStore.edit { prefs ->
      if (prefs[deviceIdKey].isNullOrBlank()) {
        prefs[deviceIdKey] = generated
      }
    }
    return context.settingsDataStore.data.first()[deviceIdKey] ?: generated
  }
}
