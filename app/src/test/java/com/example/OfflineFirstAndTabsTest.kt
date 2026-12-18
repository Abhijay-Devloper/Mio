package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.MioPreferences
import com.example.data.local.OfflineSnapshotCache
import com.example.data.model.BlockRecord
import com.example.data.model.ChatMessage
import com.example.data.model.ChatRequestStatus
import com.example.data.model.ChatThreadPreview
import com.example.data.model.MessageContent
import com.example.data.model.MessageStatus
import com.example.data.model.MipStatus
import com.example.data.model.OwnerStoryGroup
import com.example.data.model.PresenceStatus
import com.example.data.model.ReplyQuote
import com.example.data.model.ReportReason
import com.example.data.model.StoryItem
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.model.UsernameClaim
import com.example.data.remote.AuthService
import com.example.data.remote.ChatService
import com.example.data.remote.MipService
import com.example.data.remote.PresenceService
import com.example.data.remote.StoriesService
import com.example.ui.auth.ProfileViewModel
import com.example.ui.chats.ChatDetailViewModel
import com.example.ui.chats.ChatListViewModel
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OfflineFirstAndTabsTest {

  private fun baseAuthService(
    observeFlow: (String) -> Flow<UserProfile?>,
  ): AuthService = object : AuthService {
    override fun observeUserProfile(uid: String): Flow<UserProfile?> = observeFlow(uid)
    override suspend fun claimUsernameAndCreateProfile(
      uid: String,
      rawUsername: String,
      displayName: String,
      ageConfirmed: Boolean,
    ) = Result.failure<UserProfile>(IllegalStateException("Unused"))

    override suspend fun updateDisplayName(uid: String, username: String, displayName: String) =
      Result.success(Unit)

    override suspend fun updateProfile(uid: String, displayName: String, bio: String, photoUrl: String) =
      Result.success(Unit)

    override suspend fun updatePrivacy(uid: String, isPrivate: Boolean) = Result.success(Unit)
    override suspend fun checkUsernameAvailable(rawUsername: String) = Result.success(true)
    override suspend fun changeUsername(uid: String, oldUsername: String, newUsername: String) =
      Result.success(Unit)

    override suspend fun syncPublicKeyIfNeeded(profile: UserProfile) = Unit
    override suspend fun deleteAccount(uid: String, username: String) = Result.success(Unit)
  }

  private fun baseChatService(
    observeChatsFlow: (String) -> Flow<List<ChatThreadPreview>> = { flowOf(emptyList()) },
    observeChatFlow: (String, String) -> Flow<ChatThreadPreview?> = { _, _ -> flowOf(null) },
    observeMessagesFlow: (String, String, String, String) -> Flow<List<ChatMessage>> = { _, _, _, _ ->
      flowOf(emptyList())
    },
  ): ChatService = object : ChatService {
    override fun observeChats(myUid: String) = observeChatsFlow(myUid)
    override fun observeChat(chatId: String, myUid: String) = observeChatFlow(chatId, myUid)
    override fun observeMessages(
      chatId: String,
      myUid: String,
      partnerDisplayName: String,
      partnerPublicKey: String,
    ) = observeMessagesFlow(chatId, myUid, partnerDisplayName, partnerPublicKey)

    override suspend fun findUserByExactUsername(rawUsername: String, myUid: String) =
      Result.success<UsernameClaim?>(null)

    override suspend fun sendChatRequest(myProfile: UserProfile, target: UsernameClaim) =
      Result.success("chat_1")

    override suspend fun respondToChatRequest(chatId: String, accept: Boolean) = Result.success(Unit)
    override suspend fun sendMessage(
      chat: ChatThreadPreview,
      myProfile: UserProfile,
      content: MessageContent,
      replyQuote: ReplyQuote?,
    ) = Result.success(Unit)

    override suspend fun retryFailedMessage(
      chat: ChatThreadPreview,
      myProfile: UserProfile,
      messageId: String,
    ) = Result.success(Unit)

    override suspend fun markChatAsRead(
      chatId: String,
      myUid: String,
      unreadMessageIds: List<String>,
      updateLastMessagePreviewStatus: Boolean,
      sendReadReceipt: Boolean,
    ) = Unit

    override suspend fun syncOutgoingReceiptStatus(
      chatId: String,
      myUid: String,
      lastMessageStatus: MessageStatus?,
      lastMessageTimeMs: Long,
      partnerLastReadAtMs: Long,
      partnerRepliedAtMs: Long,
      partnerLastDeliveredMessageId: String,
      partnerLastReadMessageId: String,
    ) = Unit

    override suspend fun setTyping(chatId: String, myUid: String, typing: Boolean) = Unit
    override suspend fun acknowledgeIncomingDelivery(
      chatId: String,
      myUid: String,
      partnerPublicKey: String,
    ) = Unit

    override suspend fun toggleReaction(chatId: String, messageId: String, myUid: String, emoji: String) =
      Result.success(Unit)

    override suspend fun deleteMessageForMe(chatId: String, messageId: String, myUid: String) =
      Result.success(Unit)

    override suspend fun deleteMessageForEveryone(chatId: String, messageId: String, myUid: String) =
      Result.success(Unit)

    override suspend fun clearChatMessages(chatId: String, myUid: String) = Result.success(Unit)
    override suspend fun cleanupExpiredRelayDocs(myUid: String) = Unit
    override suspend fun blockUser(
      chatId: String,
      myUid: String,
      partnerUid: String,
      partnerUsername: String,
    ) = Result.success(Unit)

    override suspend fun unblockUser(chatId: String, myUid: String, partnerUid: String) =
      Result.success(Unit)

    override fun observeBlockedUsers(myUid: String) = flowOf(emptyList<BlockRecord>())
    override suspend fun unblockUserRecord(myUid: String, blockedUid: String) = Result.success(Unit)
    override suspend fun submitReport(
      myUid: String,
      reportedUid: String,
      chatId: String,
      reason: ReportReason,
      excerpt: String?,
    ) = Result.success(Unit)
  }

  private val noopPresenceService = object : PresenceService {
    override fun bindPresence(myUid: String, enabled: Boolean) = Unit
    override suspend fun goOfflineAndClear(myUid: String, removeNode: Boolean) = Unit
    override fun observeUserStatus(uid: String) = flowOf<PresenceStatus?>(null)
    override suspend fun setTyping(chatId: String, myUid: String, typing: Boolean) = Unit
    override fun observeTyping(chatId: String, partnerUid: String) = flowOf(false)
  }

  private val noopMipService = object : MipService {
    override suspend fun sendMipLetter(chat: ChatThreadPreview, myProfile: UserProfile, note: String) =
      Result.success(Unit)

    override suspend fun respondToMipLetter(
      chatId: String,
      myProfile: UserProfile,
      partnerUid: String,
      accept: Boolean,
    ) = Result.success(Unit)

    override suspend fun unlinkMip(chatId: String, myProfile: UserProfile) = Result.success(Unit)
  }

  @Test
  fun `offlineSnapshotCache persists and prunes user profile chats stories avatars and clears user`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val cache = OfflineSnapshotCache(context)
    val uid = "cache_user_1"
    cache.clearUser(uid)

    val profile = UserProfile(
      id = uid,
      uid = uid,
      username = "ishika",
      displayName = "Ishika",
      bio = "Late night tea",
      avatarUrl = "https://cdn.example.com/ishika.webp",
      publicKey = "pub_123",
      ageConfirmed = true,
      mipPartnerUid = "partner_1",
      mipChatId = "chat_1",
    )
    cache.saveUserProfile(profile)
    val loadedProfile = cache.loadUserProfile(uid)
    assertNotNull(loadedProfile)
    assertEquals("ishika", loadedProfile?.username)
    assertEquals("https://cdn.example.com/ishika.webp", loadedProfile?.avatarUrl)

    val chat = ChatThreadPreview(
      chatId = "chat_1",
      partnerUid = "partner_1",
      partnerUsername = "abhijay",
      partnerDisplayName = "Abhijay",
      partnerPublicKey = "pub_partner",
      status = ChatRequestStatus.ACCEPTED,
      initiatorUid = uid,
      blockedByMe = false,
      blockedByPartner = false,
      partnerTyping = false,
      unreadCount = 2,
      lastMessagePreview = "Home safely",
      lastMessageSenderUid = "partner_1",
      lastMessageStatus = MessageStatus.DELIVERED,
      lastMessageTimeMs = 123_456L,
      mipStatus = MipStatus.ACCEPTED,
      mipSenderUid = uid,
      mipNoteDecrypted = "",
      mipUpdatedTimeMs = 0L,
    )
    cache.saveChats(uid, listOf(chat))
    val loadedChats = cache.loadChats(uid)
    assertEquals(1, loadedChats.size)
    assertEquals("Home safely", loadedChats.first().lastMessagePreview)
    assertNotNull(cache.loadChat(uid, "chat_1"))

    val now = 1_000_000L
    val activeStory = StoryItem(
      id = "story_active",
      ownerUid = "partner_1",
      ownerUsername = "abhijay",
      ownerDisplayName = "Abhijay",
      imageUrl = "https://cdn.example.com/story_active.webp",
      cloudinaryPublicId = "mio/story_active",
      createdAtMs = now - 5_000L,
      expiresAtMs = now + 50_000L,
    )
    val expiredStory = StoryItem(
      id = "story_expired",
      ownerUid = "partner_1",
      ownerUsername = "abhijay",
      ownerDisplayName = "Abhijay",
      imageUrl = "https://cdn.example.com/story_expired.webp",
      cloudinaryPublicId = "mio/story_expired",
      createdAtMs = now - 100_000L,
      expiresAtMs = now - 1_000L,
    )
    cache.saveStories(
      uid,
      listOf(
        OwnerStoryGroup(
          ownerUid = "partner_1",
          ownerUsername = "abhijay",
          ownerDisplayName = "Abhijay",
          stories = listOf(activeStory, expiredStory),
        )
      ),
    )
    val loadedStories = cache.loadStories(uid, nowMs = now)
    assertEquals(1, loadedStories.size)
    assertEquals(listOf("story_active"), loadedStories.first().stories.map { it.id })

    cache.saveAvatarUrls(uid, mapOf("partner_1" to "https://cdn.example.com/partner.webp"))
    assertEquals("https://cdn.example.com/partner.webp", cache.loadAvatarUrls(uid)["partner_1"])

    cache.clearUser(uid)
    assertNull(cache.loadUserProfile(uid))
    assertTrue(cache.loadChats(uid).isEmpty())
    assertTrue(cache.loadStories(uid, nowMs = now).isEmpty())
    assertTrue(cache.loadAvatarUrls(uid).isEmpty())
  }

  @Test
  fun `profileViewModel opens cached profile immediately offline and exits loading on uncached offline timeout`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val cache = OfflineSnapshotCache(context)

    // 1. Cached user: remote fails with UNAVAILABLE, UI still emits Success(cached) immediately
    val cachedUid = "offline_cached_user"
    cache.clearUser(cachedUid)
    val cachedProfile = UserProfile(
      id = cachedUid,
      uid = cachedUid,
      username = "cached_mio",
      displayName = "Cached Mio",
      publicKey = "pub_cached",
      ageConfirmed = true,
    )
    cache.saveUserProfile(cachedProfile)

    val cachedVm = ProfileViewModel(
      authService = baseAuthService {
        flow {
          throw FirebaseFirestoreException(
            "Unavailable offline",
            FirebaseFirestoreException.Code.UNAVAILABLE,
          )
        }
      },
      currentUserId = cachedUid,
      offlineCache = cache,
      isNetworkOnline = { false },
    )
    val cachedCollector = launch { cachedVm.profileState.collect {} }
    try {
      val cachedDeadline = System.currentTimeMillis() + 3000L
      while (cachedVm.profileState.value is UiState.Loading && System.currentTimeMillis() < cachedDeadline) {
        ShadowLooper.idleMainLooper()
        delay(20L)
      }
      val cachedResult = cachedVm.profileState.value
      assertTrue("Expected Success from cached profile, saw $cachedResult", cachedResult is UiState.Success)
      assertEquals("cached_mio", (cachedResult as UiState.Success).data?.username)
    } finally {
      cachedCollector.cancel()
    }

    // 2. Uncached user offline whose Firestore listener hangs: times out cleanly to retryable Error, then recovers
    val uncachedUid = "offline_uncached_user"
    cache.clearUser(uncachedUid)
    var online = false
    val remoteProfileFlow = MutableStateFlow<UserProfile?>(null)
    var attempt = 0
    val uncachedVm = ProfileViewModel(
      authService = baseAuthService {
        attempt += 1
        if (attempt == 1) {
          flow { awaitCancellation() }
        } else {
          remoteProfileFlow
        }
      },
      currentUserId = uncachedUid,
      offlineCache = cache,
      isNetworkOnline = { online },
    )

    val states = mutableListOf<UiState<UserProfile?>>()
    val collector = launch {
      uncachedVm.profileState.collect { states.add(it) }
    }
    try {
      // Wait for offline 1500ms timeout to fire on Dispatchers.Main
      val deadline = System.currentTimeMillis() + 5000L
      while (states.none { it is UiState.Error } && System.currentTimeMillis() < deadline) {
        ShadowLooper.idleMainLooper(500L, TimeUnit.MILLISECONDS)
        delay(50L)
      }
      assertTrue("Expected offline timeout Error state, saw $states", states.last() is UiState.Error)

      // Now simulate connection returning and retry
      online = true
      val liveProfile = UserProfile(
        id = uncachedUid,
        uid = uncachedUid,
        username = "reconnected_mio",
        displayName = "Reconnected Mio",
        publicKey = "pub_live",
        ageConfirmed = true,
      )
      remoteProfileFlow.value = liveProfile
      uncachedVm.retryProfileLoad()

      val recoverDeadline = System.currentTimeMillis() + 3000L
      while (states.none { (it as? UiState.Success)?.data?.username == "reconnected_mio" } &&
        System.currentTimeMillis() < recoverDeadline
      ) {
        ShadowLooper.idleMainLooper()
        delay(30L)
      }
      assertEquals(
        "reconnected_mio",
        (states.lastOrNull() as? UiState.Success)?.data?.username,
      )
    } finally {
      collector.cancel()
      cache.clearUser(cachedUid)
      cache.clearUser(uncachedUid)
    }
  }

  @Test
  fun `chatListViewModel shows cached chats and stories immediately offline and preserves permission error when uncached`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val cache = OfflineSnapshotCache(context)
    val myUid = "offline_chats_user"
    cache.clearUser(myUid)

    val cachedThread = ChatThreadPreview(
      chatId = "chat_cached_1",
      partnerUid = "partner_1",
      partnerUsername = "partner",
      partnerDisplayName = "Partner",
      partnerPublicKey = "pub_p",
      status = ChatRequestStatus.ACCEPTED,
      initiatorUid = myUid,
      blockedByMe = false,
      blockedByPartner = false,
      partnerTyping = false,
      unreadCount = 0,
      lastMessagePreview = "Cached message",
      lastMessageSenderUid = "partner_1",
      lastMessageStatus = MessageStatus.DELIVERED,
      lastMessageTimeMs = 5_000L,
      mipStatus = MipStatus.NONE,
      mipSenderUid = "",
      mipNoteDecrypted = "",
      mipUpdatedTimeMs = 0L,
    )
    cache.saveChats(myUid, listOf(cachedThread))

    val now = System.currentTimeMillis()
    val validStory = StoryItem(
      id = "cached_story_valid",
      ownerUid = "partner_1",
      ownerUsername = "partner",
      ownerDisplayName = "Partner",
      imageUrl = "https://cdn.example.com/s.webp",
      cloudinaryPublicId = "mio/s",
      createdAtMs = now - 2_000L,
      expiresAtMs = now + 120_000L,
    )
    cache.saveStories(
      myUid,
      listOf(
        OwnerStoryGroup(
          ownerUid = "partner_1",
          ownerUsername = "partner",
          ownerDisplayName = "Partner",
          stories = listOf(validStory),
        )
      ),
    )

    val offlineStoriesService = object : StoriesService {
      override suspend fun fetchActiveStoriesForOwners(ownerUids: List<String>, myUid: String) =
        Result.failure<List<OwnerStoryGroup>>(IllegalStateException("Offline"))

      override fun observeActiveStoriesForOwners(ownerUids: List<String>, myUid: String) =
        flowOf(emptyList<OwnerStoryGroup>())

      override suspend fun createStoryFromFile(
        profile: UserProfile,
        storyId: String,
        file: File,
        fileName: String,
        mimeType: String,
      ) = Result.failure<StoryItem>(IllegalStateException("Unused"))

      override suspend fun toggleLike(storyId: String, myUid: String) = Result.success(emptyList<String>())
      override suspend fun deleteStory(story: StoryItem, myUid: String) = Result.success(Unit)
    }

    val offlineVm = ChatListViewModel(
      chatService = baseChatService(
        observeChatsFlow = {
          flow {
            throw FirebaseFirestoreException(
              "Offline unavailable",
              FirebaseFirestoreException.Code.UNAVAILABLE,
            )
          }
        },
      ),
      presenceService = noopPresenceService,
      preferences = MioPreferences(context),
      currentUserId = myUid,
      storiesService = offlineStoriesService,
      offlineCache = cache,
      isNetworkOnline = { false },
    )

    val deadline = System.currentTimeMillis() + 3000L
    while (
      ((offlineVm.chatsState.value as? UiState.Success)?.data.isNullOrEmpty() ||
        offlineVm.storyGroups.value.isEmpty()) &&
      System.currentTimeMillis() < deadline
    ) {
      ShadowLooper.idleMainLooper()
      delay(30L)
    }

    val chatsState = offlineVm.chatsState.value
    assertTrue(chatsState is UiState.Success)
    assertEquals(listOf("chat_cached_1"), (chatsState as UiState.Success).data.map { it.chatId })
    assertEquals(1, offlineVm.storyGroups.value.size)

    // Calling refreshStories while offline must keep cached non-expired stories
    offlineVm.refreshStories(force = true)
    ShadowLooper.idleMainLooper()
    assertEquals(1, offlineVm.storyGroups.value.size)

    // Uncached PERMISSION_DENIED must still emit UiState.Error
    val uncachedUid = "uncached_perm_denied_user"
    cache.clearUser(uncachedUid)
    val errorVm = ChatListViewModel(
      chatService = baseChatService(
        observeChatsFlow = {
          flow {
            throw FirebaseFirestoreException(
              "Permission denied",
              FirebaseFirestoreException.Code.PERMISSION_DENIED,
            )
          }
        },
      ),
      presenceService = noopPresenceService,
      preferences = MioPreferences(context),
      currentUserId = uncachedUid,
      offlineCache = cache,
      isNetworkOnline = { true },
    )
    val errDeadline = System.currentTimeMillis() + 3000L
    while (errorVm.chatsState.value !is UiState.Error && System.currentTimeMillis() < errDeadline) {
      ShadowLooper.idleMainLooper()
      delay(30L)
    }
    assertTrue(errorVm.chatsState.value is UiState.Error)

    cache.clearUser(myUid)
    cache.clearUser(uncachedUid)
  }

  @Test
  fun `chatDetailViewModel emits cached thread and local messages offline even if remote chat fails`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val cache = OfflineSnapshotCache(context)
    val myUid = "detail_offline_user"
    val chatId = "detail_chat_1"
    cache.clearUser(myUid)

    val cachedThread = ChatThreadPreview(
      chatId = chatId,
      partnerUid = "partner_1",
      partnerUsername = "partner",
      partnerDisplayName = "Partner",
      partnerPublicKey = "pub_p",
      status = ChatRequestStatus.ACCEPTED,
      initiatorUid = myUid,
      blockedByMe = false,
      blockedByPartner = false,
      partnerTyping = false,
      unreadCount = 0,
      lastMessagePreview = "Saved locally",
      lastMessageSenderUid = "partner_1",
      lastMessageStatus = MessageStatus.DELIVERED,
      lastMessageTimeMs = 9_000L,
      mipStatus = MipStatus.NONE,
      mipSenderUid = "",
      mipNoteDecrypted = "",
      mipUpdatedTimeMs = 0L,
    )
    cache.saveChats(myUid, listOf(cachedThread))

    val localMessage = ChatMessage(
      id = "msg_local_1",
      chatId = chatId,
      senderUid = "partner_1",
      recipientUid = myUid,
      content = MessageContent.Text("Still readable offline"),
      status = MessageStatus.DELIVERED,
      timestampMs = 9_000L,
    )

    val detailVm = ChatDetailViewModel(
      chatService = baseChatService(
        observeChatFlow = { _, _ ->
          flow {
            throw FirebaseFirestoreException(
              "Offline unavailable",
              FirebaseFirestoreException.Code.UNAVAILABLE,
            )
          }
        },
        observeMessagesFlow = { _, _, _, _ -> flowOf(listOf(localMessage)) },
      ),
      presenceService = noopPresenceService,
      mipService = noopMipService,
      moodFeedbackManager = null,
      preferences = MioPreferences(context),
      chatId = chatId,
      currentUserId = myUid,
      offlineCache = cache,
    )

    val chatCollector = launch { detailVm.chatState.collect {} }
    val msgCollector = launch { detailVm.messagesState.collect {} }
    try {
      val deadline = System.currentTimeMillis() + 3000L
      while (
        (detailVm.chatState.value !is UiState.Success ||
          (detailVm.messagesState.value as? UiState.Success)?.data.isNullOrEmpty()) &&
        System.currentTimeMillis() < deadline
      ) {
        ShadowLooper.idleMainLooper()
        delay(30L)
      }

      val chatRes = detailVm.chatState.value
      assertTrue(chatRes is UiState.Success)
      assertEquals("Partner", (chatRes as UiState.Success).data?.partnerDisplayName)

      val msgRes = detailVm.messagesState.value
      assertTrue(msgRes is UiState.Success)
      assertEquals(1, (msgRes as UiState.Success).data.size)
      assertEquals("msg_local_1", msgRes.data.first().id)
    } finally {
      chatCollector.cancel()
      msgCollector.cancel()
      cache.clearUser(myUid)
    }
  }

  @Test
  fun `localMessageDao markDeletedForEveryone clears payload and preserves tombstone until deletedForMe`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = com.example.data.local.MioDatabase.getInstance(context)
    val dao = db.localMessageDao()
    val myUid = "del_test_owner"
    val chatId = "del_test_owner_partner"
    dao.deleteAllForUser(myUid)

    dao.upsert(
      com.example.data.local.LocalMessageEntity(
        id = "msg_del_1",
        chatId = chatId,
        ownerUid = myUid,
        senderUid = myUid,
        recipientUid = "partner",
        type = "text",
        textBody = "Secret message",
        moodId = null,
        replyToMessageId = "prev_1",
        replyToSenderName = "Partner",
        replyToSnippet = "Earlier",
        status = "delivered",
        deletedForMe = false,
        deletedForEveryone = false,
        reactionsJson = "{\"partner\":\"❤️\"}",
        timestampMs = 10_000L,
      )
    )
    assertEquals("msg_del_1", dao.getLatestMessageId(chatId, myUid))

    dao.markDeletedForEveryone("msg_del_1", myUid)
    val updated = dao.getById("msg_del_1", myUid)!!
    assertTrue(updated.deletedForEveryone)
    assertEquals(false, updated.deletedForMe)
    assertEquals("", updated.textBody)
    assertEquals(null, updated.replyToMessageId)
    assertEquals("{}", updated.reactionsJson)

    dao.deleteById("msg_del_1", myUid)
    assertEquals(null, dao.getById("msg_del_1", myUid))
    assertEquals(null, dao.getLatestMessageId(chatId, myUid))
  }

  @Test
  fun `mergeReactionsJson preserves local and partner reactions across stale relay snapshots`() {
    val myUid = "alice"
    val partnerUid = "bob"

    val firstInsert = com.example.data.remote.FirebaseChatRepository.mergeReactionsJson(
      existingJson = null,
      remoteReactions = mapOf(partnerUid to "❤️"),
      myUid = myUid,
    )
    assertEquals(mapOf(partnerUid to "❤️"), com.example.data.remote.FirebaseChatRepository.parseReactionsJson(firstInsert))

    // Stale relay snapshot with empty remote reactions must not wipe local or rx_-applied reactions
    val existingBoth = "{\"alice\":\"😂\",\"bob\":\"❤️\"}"
    val afterStale = com.example.data.remote.FirebaseChatRepository.mergeReactionsJson(
      existingJson = existingBoth,
      remoteReactions = emptyMap(),
      myUid = myUid,
    )
    assertEquals(
      mapOf(myUid to "😂", partnerUid to "❤️"),
      com.example.data.remote.FirebaseChatRepository.parseReactionsJson(afterStale),
    )
  }

  @Test
  fun `chatDetailViewModel enforces edit window, saves edited text, and cancels cleanly`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val prefs = MioPreferences(context)
    val offlineCache = OfflineSnapshotCache(context)
    val myUid = "edit_vm_user"
    val partnerUid = "edit_vm_partner"
    val chatId = "${myUid}_$partnerUid"
    val editedCalls = mutableListOf<Triple<String, String, String>>()

    val chat = ChatThreadPreview(
      chatId = chatId,
      partnerUid = partnerUid,
      partnerUsername = "partner",
      partnerDisplayName = "Partner",
      partnerPublicKey = "pk_partner",
      status = ChatRequestStatus.ACCEPTED,
      initiatorUid = myUid,
      blockedByMe = false,
      blockedByPartner = false,
      partnerTyping = false,
      unreadCount = 0,
      lastMessagePreview = "Hello world",
      lastMessageSenderUid = myUid,
      lastMessageStatus = MessageStatus.DELIVERED,
      lastMessageTimeMs = 1_000L,
      mipStatus = MipStatus.NONE,
      mipSenderUid = "",
      mipNoteDecrypted = "",
      mipUpdatedTimeMs = 0L,
    )

    val customService = object : ChatService by baseChatService(
      observeChatFlow = { _, _ -> flowOf(chat) },
    ) {
      override suspend fun editMessage(
        chatId: String,
        messageId: String,
        myUid: String,
        newText: String,
      ): Result<Unit> {
        editedCalls.add(Triple(chatId, messageId, newText))
        return Result.success(Unit)
      }
    }

    val vm = ChatDetailViewModel(
      chatService = customService,
      presenceService = noopPresenceService,
      mipService = noopMipService,
      moodFeedbackManager = null,
      preferences = prefs,
      chatId = chatId,
      currentUserId = myUid,
      offlineCache = offlineCache,
    )

    val now = System.currentTimeMillis()
    val validOwnText = ChatMessage(
      id = "m_valid",
      chatId = chatId,
      senderUid = myUid,
      recipientUid = partnerUid,
      content = MessageContent.Text("Hello world"),
      status = MessageStatus.DELIVERED,
      timestampMs = now - 60_000L,
    )
    val expiredOwnText = validOwnText.copy(
      id = "m_expired",
      timestampMs = now - com.example.core.config.MioConstants.MESSAGE_EDIT_WINDOW_MS - 5_000L,
    )
    val partnerText = validOwnText.copy(
      id = "m_partner",
      senderUid = partnerUid,
      recipientUid = myUid,
    )
    val moodMsg = validOwnText.copy(
      id = "m_mood",
      content = MessageContent.Mood(com.example.core.config.CatMood.HAPPY, "hi"),
    )

    assertTrue(vm.canEditMessage(validOwnText, nowMs = now))
    assertEquals(false, vm.canEditMessage(expiredOwnText, nowMs = now))
    assertEquals(false, vm.canEditMessage(partnerText, nowMs = now))
    assertEquals(false, vm.canEditMessage(moodMsg, nowMs = now))

    // Start editing clears reply quote / mood and sets editingMessage
    vm.setReplyQuote(partnerText, "Me", "Partner")
    assertNotNull(vm.replyQuote.value)
    vm.startEditingMessage(validOwnText)
    assertNull(vm.replyQuote.value)
    assertEquals("m_valid", vm.editingMessage.value?.id)

    // Cancel clears editingMessage
    vm.cancelEditingMessage()
    assertNull(vm.editingMessage.value)

    // Saving unchanged text is a no-op (zero remote writes)
    vm.startEditingMessage(validOwnText)
    assertTrue(vm.saveEditedMessage(chat, validOwnText, "  Hello world  "))
    ShadowLooper.idleMainLooper()
    assertNull(vm.editingMessage.value)
    assertEquals(0, editedCalls.size)

    // Saving changed text invokes chatService.editMessage with trimmed text
    vm.startEditingMessage(validOwnText)
    assertTrue(vm.saveEditedMessage(chat, validOwnText, "  Updated message!  "))
    delay(50L)
    ShadowLooper.idleMainLooper()
    assertNull(vm.editingMessage.value)
    assertEquals(listOf(Triple(chatId, "m_valid", "Updated message!")), editedCalls)
  }
}
