package com.example

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toArgb
import com.example.core.config.CatMood
import com.example.core.config.MioConstants
import com.example.core.config.MioCopy
import com.example.core.media.WebpImageCompressor
import com.example.data.local.MioUserSettings
import com.example.data.local.UserSettingsStore
import com.example.data.model.BlockRecord
import com.example.data.model.CallStatus
import com.example.data.model.CallTransport
import com.example.data.model.CallType
import com.example.data.model.ChatMessage
import com.example.data.model.ChatRequestStatus
import com.example.data.model.ChatThreadPreview
import com.example.data.model.FriendConnectionStatus
import com.example.data.model.MessageContent
import com.example.data.model.MessageStatus
import com.example.data.model.MipStatus
import com.example.data.model.MomentItem
import com.example.data.model.PresenceStatus
import com.example.data.model.PublicProfileDoc
import com.example.data.model.ReplyQuote
import com.example.data.model.ReportReason
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.model.UsernameClaim
import com.example.data.remote.ChatService
import com.example.data.remote.MipService
import com.example.data.remote.MomentsService
import com.example.data.remote.PresenceService
import com.example.data.remote.PublicProfileService
import com.example.data.remote.toHumanMessage
import com.example.ui.chats.ChatDetailViewModel
import com.example.ui.chats.ChatListViewModel
import com.example.ui.chats.TypingFadeController
import com.example.ui.chats.WaterDropFlightController
import com.example.ui.chats.computeTextDiffEdit
import com.example.ui.chats.expandToVisualClusterRange
import com.example.ui.profile.OtherUserProfileViewModel
import com.example.ui.theme.MioColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

  @Test
  fun username_and_safe_id_validation_rules() {
    assertTrue(MioConstants.USERNAME_REGEX.matches("mayank_01"))
    assertTrue(MioConstants.USERNAME_REGEX.matches("mio_two"))
    assertFalse(MioConstants.USERNAME_REGEX.matches("ab"))
    assertFalse(MioConstants.USERNAME_REGEX.matches("Upper_Case"))
    assertFalse(MioConstants.USERNAME_REGEX.matches("bad-char"))
    assertFalse(MioConstants.USERNAME_REGEX.matches("has space"))

    assertTrue("admin" in MioConstants.RESERVED_USERNAMES)
    assertTrue("support" in MioConstants.RESERVED_USERNAMES)
    assertTrue("mio" in MioConstants.RESERVED_USERNAMES)

    assertTrue(MioConstants.SAFE_ID_REGEX.matches("uidA_uidB-123"))
    assertFalse(MioConstants.SAFE_ID_REGEX.matches(""))
    assertFalse(MioConstants.SAFE_ID_REGEX.matches("bad/path"))
    assertFalse(MioConstants.SAFE_ID_REGEX.matches("../etc/passwd"))
  }

  @Test
  fun exact_palette_tokens_match_specification() {
    assertEquals(0xFF000000.toInt(), MioColors.PureBlack.toArgb())
    assertEquals(0xFF121212.toInt(), MioColors.CardSurface.toArgb())
    assertEquals(0xFF1C1C1E.toInt(), MioColors.ReceivedBubble.toArgb())
    assertEquals(0xFFFE8492.toInt(), MioColors.RoseAccent.toArgb())
    assertEquals(0xFFFFFFFF.toInt(), MioColors.PrimaryText.toArgb())
    assertEquals(0xFFA0A0A0.toInt(), MioColors.MutedText.toArgb())
    assertEquals(0xFFFF6B35.toInt(), MioColors.DangerEmber.toArgb())
    assertEquals(0xFF5196CE.toInt(), MioColors.TwilightBlue.toArgb())
    assertEquals(0xFF22C55E.toInt(), MioColors.OnlineGreen.toArgb())
    assertEquals(0xFF2DC653.toInt(), MioColors.CallIconGreen.toArgb())
    assertEquals(0xFFCAF0F8.toInt(), MioColors.VideoCallIconIce.toArgb())
    assertEquals(0xFFFFB09C.toInt(), MioColors.StoryPeachDot.toArgb())
    assertEquals(0xFF14532D.toInt(), MioColors.StoryUnseenDarkGreen.toArgb())
    assertEquals(16f / 9f, MioConstants.INTRO_VIDEO_ASPECT_RATIO, 0.0001f)
  }

  @Test
  fun liquid_glass_physics_and_magnification_bounds_are_controlled() {
    assertEquals(1.0f, com.example.ui.theme.MioLiquidPhysics.minMagnification, 0.0001f)
    assertTrue(com.example.ui.theme.MioLiquidPhysics.searchBarFocusMaxMag in 1.01f..1.06f)
    assertTrue(com.example.ui.theme.MioLiquidPhysics.searchLensMaxMag in 1.10f..1.32f)
    assertEquals(1.0f, com.example.ui.theme.MioLiquidPhysics.navLensRestMag, 0.0001f)
    assertTrue(com.example.ui.theme.MioLiquidPhysics.navLensMaxMag in 1.10f..1.20f)
    assertTrue(com.example.ui.theme.MioLiquidPhysics.maxStretchFraction in 0.05f..0.16f)
    assertTrue(com.example.ui.theme.MioLiquidPhysics.lensTranslateDamping in 0.5f..0.95f)
    assertTrue(com.example.ui.theme.MioLiquidPhysics.lensMagDamping in 0.5f..0.95f)
  }

  @Test
  fun mood_registry_covers_all_five_phase1_moods() {
    val ids = CatMood.entries.map { it.id }.toSet()
    assertEquals(setOf("happy", "sad", "tired", "bored", "angry"), ids)
    for (mood in CatMood.entries) {
      assertNotNull(CatMood.fromId(mood.id))
      assertEquals(mood.hapticTimingsMs.size, mood.hapticAmplitudes.size)
      assertTrue(mood.soundAssetKey.startsWith("cat_"))
    }
    assertNull(CatMood.fromId("unknown"))
  }

  @Test
  fun rate_limit_and_quota_constants_are_strictly_bounded() {
    assertTrue(MioConstants.TYPING_THROTTLE_MS >= 3_000L)
    assertTrue(MioConstants.TYPING_IDLE_TIMEOUT_MS >= 5_000L)
    assertTrue(MioConstants.TYPING_STALE_TIMEOUT_MS > MioConstants.TYPING_IDLE_TIMEOUT_MS)
    assertEquals(24L, MioConstants.MIP_COOLDOWN_HOURS)
    assertEquals(2000, MioConstants.MAX_MESSAGE_LENGTH)
    assertTrue(MioConstants.CHATS_QUERY_LIMIT in 1L..100L)
    assertTrue(MioConstants.MESSAGES_QUERY_LIMIT in 1L..200L)
    assertEquals(
      listOf("stun:stun.l.google.com:19302", "stun:stun1.l.google.com:19302"),
      MioConstants.GOOGLE_STUN_URLS,
    )
    assertTrue(MioConstants.CALL_RING_TIMEOUT_MS >= 30_000L)
    assertTrue(MioConstants.CALL_DISCONNECT_GRACE_MS >= 3_000L)
  }

  @Test
  fun webrtc_call_models_and_ice_stun_defaults_are_valid() {
    assertEquals(CallType.AUDIO, CallType.fromWire("audio"))
    assertEquals(CallType.VIDEO, CallType.fromWire("video"))
    assertEquals(CallType.AUDIO, CallType.fromWire("unknown"))

    assertFalse(CallStatus.CONNECTING.isTerminal)
    assertEquals(CallStatus.CONNECTING, CallStatus.fromWire("connecting"))
    assertFalse(CallStatus.RINGING.isTerminal)
    assertFalse(CallStatus.CONNECTED.isTerminal)
    assertTrue(CallStatus.ENDED.isTerminal)
    assertTrue(CallStatus.DECLINED.isTerminal)
    assertTrue(CallStatus.MISSED.isTerminal)
    assertEquals(CallTransport.RTDB, CallTransport.valueOf("RTDB"))
    assertEquals(CallTransport.FIRESTORE, CallTransport.valueOf("FIRESTORE"))
    assertEquals(
      listOf("stun:stun.l.google.com:19302", "stun:stun1.l.google.com:19302"),
      MioConstants.GOOGLE_STUN_URLS,
    )
  }

  @Test
  fun push_relay_endpoint_resolution_and_active_chat_tracker_behave_safely() {
    assertEquals(
      "https://mio-push.vercel.app/api/notify",
      com.example.core.notifications.OkHttpPushNotificationRelay.resolveEndpointUrl(
        explicitPushUrl = "https://mio-push.vercel.app/api/notify/",
        turnFunctionUrl = "",
      ),
    )
    assertEquals(
      "https://mio-push.vercel.app/api/notify",
      com.example.core.notifications.OkHttpPushNotificationRelay.resolveEndpointUrl(
        explicitPushUrl = "https://mio-push.vercel.app",
        turnFunctionUrl = "",
      ),
    )
    assertEquals(
      "https://mio-push.vercel.app/api/notify",
      com.example.core.notifications.OkHttpPushNotificationRelay.resolveEndpointUrl(
        explicitPushUrl = "\"https://mio-push.vercel.app/\"",
        turnFunctionUrl = "",
      ),
    )
    assertEquals(
      "https://mio-backend.vercel.app/api/notify",
      com.example.core.notifications.OkHttpPushNotificationRelay.resolveEndpointUrl(
        explicitPushUrl = "",
        turnFunctionUrl = "https://mio-backend.vercel.app/api/turn",
      ),
    )
    assertNull(
      com.example.core.notifications.OkHttpPushNotificationRelay.resolveEndpointUrl(
        explicitPushUrl = "YOUR_BACKEND_PUSH_URL",
        turnFunctionUrl = "",
      ),
    )
    assertNull(
      com.example.core.notifications.OkHttpPushNotificationRelay.resolveEndpointUrl(
        explicitPushUrl = "https://your-vercel-app.vercel.app/api/notify",
        turnFunctionUrl = "",
      ),
    )
    assertNull(
      com.example.core.notifications.OkHttpPushNotificationRelay.resolveEndpointUrl(
        explicitPushUrl = "http://insecure.example.com/api/notify",
        turnFunctionUrl = "https://asia-southeast1-proj.cloudfunctions.net/getTurnCredentials",
      ),
    )

    com.example.core.notifications.ActiveChatTracker.setAppForegrounded(false)
    com.example.core.notifications.ActiveChatTracker.setActiveChatId("chat_42")
    assertFalse(com.example.core.notifications.ActiveChatTracker.shouldSuppressMessageNotification("chat_42"))

    com.example.core.notifications.ActiveChatTracker.setAppForegrounded(true)
    assertTrue(com.example.core.notifications.ActiveChatTracker.shouldSuppressMessageNotification("chat_42"))
    assertFalse(com.example.core.notifications.ActiveChatTracker.shouldSuppressMessageNotification("chat_99"))
    com.example.core.notifications.ActiveChatTracker.setAppForegrounded(false)
    com.example.core.notifications.ActiveChatTracker.setActiveChatId(null)
  }

  @Test
  fun error_handler_strips_internal_details_and_maps_human_messages() {
    val internalRuntime = RuntimeException("NullPointerException at Foo.kt:99")
    assertEquals("Unable to send.", toHumanMessage(internalRuntime, "Unable to send."))

    val safeValidation = IllegalArgumentException("Please enter a valid username.")
    assertEquals("Please enter a valid username.", toHumanMessage(safeValidation, "Fallback"))

    val leakyValidation = IllegalStateException("Firebase internal path /databases/abc failed")
    assertEquals("Fallback", toHumanMessage(leakyValidation, "Fallback"))
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun chat_detail_viewmodel_throttles_rtdb_typing_and_debounces_send() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    Dispatchers.setMain(dispatcher)
    try {
      val fakeChat = FakeChatService()
      val fakePresence = FakePresenceService()
      val vm = ChatDetailViewModel(
        chatService = fakeChat,
        presenceService = fakePresence,
        mipService = FakeMipService(),
        moodFeedbackManager = null,
        preferences = object : UserSettingsStore {
          override val settings: Flow<MioUserSettings> = MutableStateFlow(MioUserSettings())
        },
        chatId = "chat_1",
        currentUserId = "uid_1",
      )

      // Rapid keystrokes within 3s should produce only 1 RTDB typing=true write
      vm.onComposerTextChanged("h")
      runCurrent()
      vm.onComposerTextChanged("he")
      runCurrent()
      vm.onComposerTextChanged("hey")
      runCurrent()
      assertEquals(listOf(true), fakePresence.typingWrites)
      assertEquals(listOf(true), fakeChat.firestoreTypingWrites)

      // Idle clear fires after 5 seconds
      advanceTimeBy(MioConstants.TYPING_IDLE_TIMEOUT_MS + 50L)
      advanceUntilIdle()
      assertEquals(listOf(true, false), fakePresence.typingWrites)
      assertEquals(listOf(true, false), fakeChat.firestoreTypingWrites)

      // Double-tap send within debounce window sends only once; blank without mood is ignored
      val thread = sampleAcceptedThread()
      val profile = UserProfile(uid = "uid_1", username = "me", displayName = "Me", publicKey = "mypub")
      assertFalse(vm.sendMessage(thread, profile, "   "))
      assertTrue(vm.sendMessage(thread, profile, "Hello!"))
      assertFalse(vm.sendMessage(thread, profile, "Hello!"))
      advanceUntilIdle()
      assertEquals(1, fakeChat.sentBodies.size)

      vm.clearChatHistory(thread)
      advanceUntilIdle()
      assertEquals(listOf("chat_1"), fakeChat.clearedChats)
    } finally {
      Dispatchers.resetMain()
    }
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun chat_detail_overlays_rtdb_presence_and_syncs_outgoing_receipts() {
    val dispatcher = StandardTestDispatcher()
    Dispatchers.setMain(dispatcher)
    try {
      runTest(dispatcher) {
        val threadFlow = MutableStateFlow<ChatThreadPreview?>(
          sampleAcceptedThread().copy(
            lastMessageSenderUid = "uid_1",
            lastMessageStatus = MessageStatus.SENT,
            lastMessageTimeMs = 1_000L,
          )
        )
        val fakeChat = FakeChatService(chatFlow = threadFlow)
        val fakePresence = FakePresenceService()
        val vm = ChatDetailViewModel(
          chatService = fakeChat,
          presenceService = fakePresence,
          mipService = FakeMipService(),
          moodFeedbackManager = null,
          preferences = object : UserSettingsStore {
            override val settings: Flow<MioUserSettings> = MutableStateFlow(MioUserSettings())
          },
          chatId = "chat_1",
          currentUserId = "uid_1",
        )

        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
          vm.chatState.collect()
        }

        fakePresence.partnerStatus.value = PresenceStatus(state = "online", lastActiveMs = 5_000L)
        fakePresence.partnerTyping.value = true
        advanceUntilIdle()

        val active = (vm.chatState.value as UiState.Success).data!!
        assertTrue(active.partnerOnline)
        assertTrue(active.partnerTyping)
        assertEquals(5_000L, active.partnerLastActiveMs)

        // Firestore typing fallback alone keeps partnerTyping true even if RTDB typing is false
        fakePresence.partnerTyping.value = false
        threadFlow.value = active.copy(partnerTyping = true)
        runCurrent()
        val fsTypingOnly = (vm.chatState.value as UiState.Success).data!!
        assertTrue(fsTypingOnly.partnerTyping)

        // Stale Firestore typing expires automatically after TYPING_STALE_TIMEOUT_MS
        advanceTimeBy(MioConstants.TYPING_STALE_TIMEOUT_MS + 100L)
        runCurrent()
        val expired = (vm.chatState.value as UiState.Success).data!!
        assertFalse(expired.partnerTyping)

        // Blocking hides partner presence & typing in UI state
        threadFlow.value = active.copy(blockedByMe = true)
        runCurrent()
        val blocked = (vm.chatState.value as UiState.Success).data!!
        assertFalse(blocked.partnerOnline)
        assertFalse(blocked.partnerTyping)
        assertEquals(0L, blocked.partnerLastActiveMs)

        // Outgoing receipt status from Firestore chat doc promotes Room outgoing rows
        threadFlow.value = sampleAcceptedThread().copy(
          lastMessageSenderUid = "uid_1",
          lastMessageStatus = MessageStatus.DELIVERED,
          lastMessageTimeMs = 2_000L,
        )
        advanceUntilIdle()
        assertEquals(listOf(MessageStatus.DELIVERED), fakeChat.syncedReceiptStatuses)

        collectJob.cancel()
        advanceTimeBy(5_100L)
        advanceUntilIdle()
      }
    } finally {
      Dispatchers.resetMain()
    }
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun chat_list_double_delete_keeps_preview_cleared_and_shows_only_newer_messages() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    Dispatchers.setMain(dispatcher)
    try {
      val initialThread = sampleAcceptedThread().copy(
        lastMessagePreview = "Goodnight my love",
        lastMessageSenderUid = "uid_2",
        lastMessageStatus = MessageStatus.DELIVERED,
        lastMessageTimeMs = 1_000_000L,
        unreadCount = 3,
      )
      val chatsFlow = MutableStateFlow(listOf(initialThread))
      val clearedFlow = MutableStateFlow<Map<String, Long>>(emptyMap())
      val fakeStore = object : UserSettingsStore {
        override val settings: Flow<MioUserSettings> = MutableStateFlow(MioUserSettings())
        override fun observeClearedChatTimestamps(uid: String): Flow<Map<String, Long>> = clearedFlow
        override suspend fun getChatClearedAt(uid: String, chatId: String): Long =
          clearedFlow.value[chatId] ?: 0L
        override suspend fun setChatClearedAt(uid: String, chatId: String, timestampMs: Long) {
          val mutable = clearedFlow.value.toMutableMap()
          if (timestampMs <= 0L) mutable.remove(chatId) else mutable[chatId] = timestampMs
          clearedFlow.value = mutable
        }
        override suspend fun advanceChatClearedAt(uid: String, chatId: String, minTimestampMs: Long) {
          val mutable = clearedFlow.value.toMutableMap()
          val existing = mutable[chatId] ?: 0L
          mutable[chatId] = maxOf(existing, minTimestampMs, 1L)
          clearedFlow.value = mutable
        }
      }
      val fakeChat = FakeChatService(chatsFlow = chatsFlow)
      val vm = ChatListViewModel(
        chatService = fakeChat,
        presenceService = FakePresenceService(),
        preferences = fakeStore,
        currentUserId = "uid_1",
      )

      val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
        vm.chatsState.collect()
      }
      advanceUntilIdle()

      val beforeDelete = (vm.chatsState.value as UiState.Success).data.single()
      assertEquals("Goodnight my love", beforeDelete.lastMessagePreview)
      assertEquals(3, beforeDelete.unreadCount)

      // 1st delete from outside the chat
      vm.clearChatHistory(beforeDelete)
      advanceUntilIdle()

      val afterFirstDelete = (vm.chatsState.value as UiState.Success).data.single()
      assertEquals(MioCopy.EMPTY_THREAD_PREVIEW, afterFirstDelete.lastMessagePreview)
      assertEquals(0L, afterFirstDelete.lastMessageTimeMs)
      assertEquals("", afterFirstDelete.lastMessageSenderUid)
      assertEquals(0, afterFirstDelete.unreadCount)

      // 2nd delete from outside the chat using the already-masked row (lastMessageTimeMs == 0L)
      vm.clearChatHistory(afterFirstDelete)
      advanceUntilIdle()

      val afterSecondDelete = (vm.chatsState.value as UiState.Success).data.single()
      assertEquals(MioCopy.EMPTY_THREAD_PREVIEW, afterSecondDelete.lastMessagePreview)
      assertEquals(0L, afterSecondDelete.lastMessageTimeMs)
      assertEquals("", afterSecondDelete.lastMessageSenderUid)
      assertEquals(0, afterSecondDelete.unreadCount)
      assertEquals(listOf("chat_1", "chat_1"), fakeChat.clearedChats)
      assertEquals(1_000_000L, clearedFlow.value["chat_1"])

      // A newer incoming message after the cleared watermark appears normally
      chatsFlow.value = listOf(
        initialThread.copy(
          lastMessagePreview = "Morning!",
          lastMessageTimeMs = 2_000_000L,
          unreadCount = 1,
        )
      )
      advanceUntilIdle()

      val afterNewMessage = (vm.chatsState.value as UiState.Success).data.single()
      assertEquals("Morning!", afterNewMessage.lastMessagePreview)
      assertEquals(2_000_000L, afterNewMessage.lastMessageTimeMs)
      assertEquals(1, afterNewMessage.unreadCount)

      collectJob.cancel()
    } finally {
      Dispatchers.resetMain()
    }
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun other_user_profile_viewmodel_tracks_friend_states_and_moments() {
    val dispatcher = StandardTestDispatcher()
    Dispatchers.setMain(dispatcher)
    try {
      runTest(dispatcher) {
        val chatFlow = MutableStateFlow<ChatThreadPreview?>(null)
        val fakeChat = FakeChatService(chatFlow = chatFlow)
        val fakePresence = FakePresenceService()
        val fakePublicProfile = FakePublicProfileService(
          MutableStateFlow(
            PublicProfileDoc(
              uid = "uid_2",
              username = "partner",
              displayName = "Partner",
              bio = "Moonlit walks",
              avatarUrl = "https://res.cloudinary.com/mmx0gyph/image/upload/v1/avatar.jpg",
              bannerUrl = "https://res.cloudinary.com/mmx0gyph/image/upload/v1/banner.jpg",
              publicKey = "partner_pub",
              connectionsCount = 4,
              mipActive = true,
              mipPartnerName = "Me",
            )
          )
        )
        val fakeMoments = FakeMomentsService(
          MutableStateFlow(
            listOf(
              MomentItem(
                id = "m_1",
                authorUid = "uid_2",
                authorUsername = "partner",
                authorDisplayName = "Partner",
                authorAvatarUrl = "https://res.cloudinary.com/mmx0gyph/image/upload/v1/avatar.jpg",
                imageUrl = "https://res.cloudinary.com/mmx0gyph/image/upload/v1/m1.jpg",
                caption = "Evening tea",
                createdAtMs = 1_000L,
              )
            )
          )
        )
        val vm = OtherUserProfileViewModel(
          publicProfileService = fakePublicProfile,
          momentsService = fakeMoments,
          chatService = fakeChat,
          presenceService = fakePresence,
          myProfile = UserProfile(uid = "uid_1", username = "me", displayName = "Me", publicKey = "mypub"),
          targetUid = "uid_2",
        )

        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
          vm.uiState.collect()
        }
        advanceUntilIdle()

        val initial = vm.uiState.value
        assertEquals(FriendConnectionStatus.NONE, initial.connectionStatus)
        val resolvedProfile = (initial.profileState as UiState.Success).data
        assertEquals("Partner", resolvedProfile.displayName)
        assertEquals("https://res.cloudinary.com/mmx0gyph/image/upload/v1/avatar.jpg", resolvedProfile.avatarUrl)
        assertEquals("https://res.cloudinary.com/mmx0gyph/image/upload/v1/banner.jpg", resolvedProfile.bannerUrl)
        assertEquals(1, (initial.momentsState as UiState.Success).data.size)

        // Tap Add Friend -> sends chat request
        vm.sendFriendRequest()
        advanceUntilIdle()
        assertEquals(listOf("uid_2"), fakeChat.sentRequestsTo)

        // Firestore updates chat to outgoing PENDING -> REQUEST_SENT
        chatFlow.value = sampleAcceptedThread().copy(
          status = ChatRequestStatus.PENDING,
          initiatorUid = "uid_1",
        )
        advanceUntilIdle()
        assertEquals(FriendConnectionStatus.REQUEST_SENT, vm.uiState.value.connectionStatus)

        // Incoming PENDING -> REQUEST_RECEIVED
        chatFlow.value = sampleAcceptedThread().copy(
          status = ChatRequestStatus.PENDING,
          initiatorUid = "uid_2",
        )
        advanceUntilIdle()
        assertEquals(FriendConnectionStatus.REQUEST_RECEIVED, vm.uiState.value.connectionStatus)

        // Accepted -> FRIENDS + online status visible
        fakePresence.partnerStatus.value = PresenceStatus(state = "online", lastActiveMs = 10_000L)
        chatFlow.value = sampleAcceptedThread()
        advanceUntilIdle()
        assertEquals(FriendConnectionStatus.FRIENDS, vm.uiState.value.connectionStatus)
        assertTrue(vm.uiState.value.isOnline)

        // Blocked hides online status and switches button state to BLOCKED
        chatFlow.value = sampleAcceptedThread().copy(blockedByMe = true)
        advanceUntilIdle()
        assertEquals(FriendConnectionStatus.BLOCKED, vm.uiState.value.connectionStatus)
        assertFalse(vm.uiState.value.isOnline)

        collectJob.cancel()
        advanceTimeBy(5_100L)
        advanceUntilIdle()
      }
    } finally {
      Dispatchers.resetMain()
    }
  }

  @Test
  fun webp_compressor_scales_large_images_and_never_upscales_small_images() {
    // Landscape > 1440 preserves aspect ratio
    assertEquals(1440 to 720, WebpImageCompressor.computeTargetDimensions(2880, 1440, 1440))
    // Portrait > 1440 preserves aspect ratio
    assertEquals(720 to 1440, WebpImageCompressor.computeTargetDimensions(1800, 3600, 1440))
    // Exact boundary 1440 stays unchanged
    assertEquals(1440 to 1080, WebpImageCompressor.computeTargetDimensions(1440, 1080, 1440))
    // Smaller images are NEVER upscaled
    assertEquals(800 to 600, WebpImageCompressor.computeTargetDimensions(800, 600, 1440))
    assertEquals(320 to 480, WebpImageCompressor.computeTargetDimensions(320, 480, 1440))

    // Safe power-of-2 downsampling for large camera photos
    assertEquals(4, WebpImageCompressor.calculateInSampleSize(6000, 4000, 1440))
    assertEquals(2, WebpImageCompressor.calculateInSampleSize(3000, 2000, 1440))
    assertEquals(1, WebpImageCompressor.calculateInSampleSize(1200, 900, 1440))

    // WebP quality constant sits in visually lossless 80-85 range
    assertTrue(MioConstants.IMAGE_WEBP_QUALITY in 80..85)
    assertEquals(1440, MioConstants.IMAGE_COMPRESS_MAX_EDGE_PX)
  }

  private fun sampleAcceptedThread() = ChatThreadPreview(
    chatId = "chat_1",
    partnerUid = "uid_2",
    partnerUsername = "partner",
    partnerDisplayName = "Partner",
    partnerPublicKey = "pub",
    status = ChatRequestStatus.ACCEPTED,
    initiatorUid = "uid_1",
    blockedByMe = false,
    blockedByPartner = false,
    partnerTyping = false,
    unreadCount = 0,
    lastMessagePreview = "",
    lastMessageSenderUid = "",
    lastMessageStatus = null,
    lastMessageTimeMs = 0L,
    mipStatus = MipStatus.NONE,
    mipSenderUid = "",
    mipNoteDecrypted = "",
    mipUpdatedTimeMs = 0L,
  )

  @Test
  fun typing_fade_controller_preserves_emoji_hindi_and_autocorrect_clusters() {
    // 1. Surrogate pair emoji appended to existing text never splits the surrogate pair
    val withEmoji = "Hi 😀"
    val emojiDiff = computeTextDiffEdit("Hi ", withEmoji)
    assertEquals(3, emojiDiff.rawStart)
    assertEquals(5, emojiDiff.rawAddedEnd)
    val emojiCluster = expandToVisualClusterRange(withEmoji, emojiDiff.rawStart, emojiDiff.rawAddedEnd)
    assertEquals(3 until 5, emojiCluster)

    // 2. ZWJ family emoji stays one atomic visual cluster
    val family = "👨\u200D👩\u200D👧"
    val zwjText = "Hey $family"
    val zwjDiff = computeTextDiffEdit("Hey ", zwjText)
    val zwjCluster = expandToVisualClusterRange(zwjText, zwjDiff.rawStart, zwjDiff.rawAddedEnd)
    assertEquals(4 until zwjText.length, zwjCluster)

    // 3. Hindi Devanagari conjunct ("नमस्त" -> "नमस्ते") expands backward across virama so "स्ते" is atomic
    val hindiPrev = "नमस्त"
    val hindiNext = "नमस्ते"
    val hindiDiff = computeTextDiffEdit(hindiPrev, hindiNext)
    val hindiCluster = expandToVisualClusterRange(hindiNext, hindiDiff.rawStart, hindiDiff.rawAddedEnd)
    assertEquals("स्ते", hindiNext.substring(hindiCluster.first, hindiCluster.last + 1))

    // 4. TypingFadeController steps smoothly over 200ms and prunes on deletion or completion
    val controller = TypingFadeController(durationMs = 200L)
    controller.onTextChanged("a")
    assertEquals(1, controller.runs.size)
    assertEquals(0f, controller.alphaForRun(controller.runs[0]), 0.001f)

    controller.stepFrame(1_000_000_000L)
    controller.stepFrame(1_100_000_000L) // +100ms
    assertTrue(controller.alphaForRun(controller.runs[0]) > 0.3f)

    // Autocorrect replacement: "teh" -> "the " only fades the changed suffix
    controller.reset("teh")
    controller.onTextChanged("the ")
    assertEquals(1, controller.runs.size)
    assertEquals(1, controller.runs[0].startOffset)
    assertEquals(4, controller.runs[0].endOffset)

    // Backspace removes nothing new and clears/shifts cleanly
    controller.stepFrame(2_000_000_000L)
    controller.stepFrame(2_250_000_000L)
    assertFalse(controller.hasActiveRuns)
    controller.onTextChanged("the")
    assertFalse(controller.hasActiveRuns)
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun chat_detail_viewmodel_allows_rapid_repeated_distinct_sends() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    Dispatchers.setMain(dispatcher)
    try {
      val fakeChat = FakeChatService()
      val vm = ChatDetailViewModel(
        chatService = fakeChat,
        presenceService = FakePresenceService(),
        mipService = FakeMipService(),
        moodFeedbackManager = null,
        preferences = object : UserSettingsStore {
          override val settings: Flow<MioUserSettings> = MutableStateFlow(MioUserSettings())
        },
        chatId = "chat_1",
        currentUserId = "uid_1",
      )
      val thread = sampleAcceptedThread()
      val profile = UserProfile(uid = "uid_1", username = "me", displayName = "Me", publicKey = "mypub")

      assertTrue(vm.sendMessage(thread, profile, "First rapid line"))
      assertTrue(vm.sendMessage(thread, profile, "Second rapid\nmulti-line message"))
      assertTrue(vm.sendMessage(thread, profile, "Third rapid line"))
      // Identical back-to-back double-tap is still guarded
      assertFalse(vm.sendMessage(thread, profile, "Third rapid line"))
      advanceUntilIdle()
      assertEquals(3, fakeChat.sentBodies.size)
    } finally {
      Dispatchers.resetMain()
    }
  }

  @Test
  fun water_drop_flight_controller_tracks_rapid_sends_and_swaps_cleanly() {
    val controller = WaterDropFlightController()
    val existing = ChatMessage(
      id = "msg_0",
      chatId = "chat_1",
      senderUid = "uid_1",
      recipientUid = "uid_2",
      content = MessageContent.Text("Earlier"),
      timestampMs = 1_000L,
    )
    controller.seedExistingMessages(listOf(existing), "uid_1")

    val source = Rect(40f, 1600f, 800f, 1720f)
    val viewport = Rect(0f, 200f, 1080f, 1580f)
    val f1 = controller.launchFlight("Hey!", null, null, source, 40f, viewport, 3f)
    val f2 = controller.launchFlight("Line 1\nLine 2\nLine 3", null, null, source, 40f, viewport, 3f)

    assertEquals(2, controller.activeFlights.size)

    val m1 = ChatMessage(
      id = "msg_1",
      chatId = "chat_1",
      senderUid = "uid_1",
      recipientUid = "uid_2",
      content = MessageContent.Text("Hey!"),
      timestampMs = 2_000L,
    )
    val m2 = ChatMessage(
      id = "msg_2",
      chatId = "chat_1",
      senderUid = "uid_1",
      recipientUid = "uid_2",
      content = MessageContent.Text("Line 1\nLine 2\nLine 3"),
      timestampMs = 2_050L,
    )
    // Frame-0 lookup hides newly arrived outgoing messages even before onMessagesUpdated commits
    assertEquals(setOf("msg_1", "msg_2"), controller.computeHiddenMessageIds(listOf(existing, m1, m2), "uid_1"))

    controller.onMessagesUpdated(listOf(existing, m1, m2), "uid_1")

    assertEquals("msg_1", f1.matchedMessageId)
    assertEquals("msg_2", f2.matchedMessageId)
    assertEquals(setOf("msg_1", "msg_2"), controller.hiddenMessageIds)

    val target1 = Rect(500f, 1300f, 1030f, 1410f)
    controller.reportBubbleBounds("msg_1", target1)
    assertEquals(target1, f1.liveTargetRectInRoot)

    controller.tryCompleteFlight(f1.id)
    assertEquals(setOf("msg_2"), controller.hiddenMessageIds)

    controller.tryCompleteFlight(f2.id)
    assertTrue(controller.activeFlights.isEmpty())
    assertTrue(controller.hiddenMessageIds.isEmpty())
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun chat_detail_viewmodel_sends_valid_voice_note_and_rejects_empty_or_oversized() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    Dispatchers.setMain(dispatcher)
    val tempFiles = mutableListOf<java.io.File>()
    try {
      val fakeChat = FakeChatService()
      val vm = ChatDetailViewModel(
        chatService = fakeChat,
        presenceService = FakePresenceService(),
        mipService = FakeMipService(),
        moodFeedbackManager = null,
        preferences = object : UserSettingsStore {
          override val settings: Flow<MioUserSettings> = MutableStateFlow(MioUserSettings())
        },
        chatId = "chat_1",
        currentUserId = "uid_1",
      )
      val thread = sampleAcceptedThread()
      val profile = UserProfile(uid = "uid_1", username = "me", displayName = "Me", publicKey = "mypub")

      val emptyFile = java.io.File.createTempFile("voice_empty_", ".m4a").also { tempFiles.add(it) }
      vm.sendVoiceNote(thread, profile, emptyFile)
      advanceUntilIdle()
      assertTrue(fakeChat.sentVoicePaths.isEmpty())
      assertFalse(emptyFile.exists())

      val oversizedFile = java.io.File.createTempFile("voice_big_", ".m4a").apply {
        writeBytes(ByteArray(MioConstants.VOICE_NOTE_MAX_BYTES + 1))
      }.also { tempFiles.add(it) }
      vm.sendVoiceNote(thread, profile, oversizedFile)
      advanceUntilIdle()
      assertTrue(fakeChat.sentVoicePaths.isEmpty())
      assertFalse(oversizedFile.exists())
      assertEquals(MioCopy.VOICE_TOO_LARGE_ERROR, vm.bannerNotice.value)

      val validFile = java.io.File.createTempFile("voice_ok_", ".m4a").apply {
        writeBytes(byteArrayOf(0x01, 0x02, 0x03, 0x04))
      }.also { tempFiles.add(it) }
      vm.sendVoiceNote(thread, profile, validFile)
      advanceUntilIdle()
      assertEquals(listOf(validFile.absolutePath), fakeChat.sentVoicePaths)
    } finally {
      tempFiles.forEach { it.delete() }
      Dispatchers.resetMain()
    }
  }

  @Test
  fun format_last_active_formats_whatsapp_style_timestamps_across_ranges() {
    val nowCal = java.util.Calendar.getInstance().apply {
      set(2026, java.util.Calendar.DECEMBER, 13, 14, 20, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }
    val todayCal = java.util.Calendar.getInstance().apply {
      set(2026, java.util.Calendar.DECEMBER, 13, 2, 36, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }
    val yesterdayCal = java.util.Calendar.getInstance().apply {
      set(2026, java.util.Calendar.DECEMBER, 12, 2, 36, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }
    val threeDaysAgoCal = java.util.Calendar.getInstance().apply {
      set(2026, java.util.Calendar.DECEMBER, 10, 2, 36, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }
    val twoWeeksAgoSameYearCal = java.util.Calendar.getInstance().apply {
      set(2026, java.util.Calendar.NOVEMBER, 20, 9, 15, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }
    val lastYearCal = java.util.Calendar.getInstance().apply {
      set(2025, java.util.Calendar.DECEMBER, 5, 19, 5, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }

    assertEquals("", com.example.ui.chats.formatLastActive(0L, nowCal.timeInMillis))
    assertEquals(
      "Active on 2:36 am today",
      com.example.ui.chats.formatLastActive(todayCal.timeInMillis, nowCal.timeInMillis),
    )
    assertEquals(
      "Active on 2:36 am yesterday",
      com.example.ui.chats.formatLastActive(yesterdayCal.timeInMillis, nowCal.timeInMillis),
    )

    val locale = java.util.Locale.getDefault()
    val expectedWeekday = java.text.SimpleDateFormat("EEE", locale).format(threeDaysAgoCal.time)
    assertEquals(
      "Active on $expectedWeekday at 2:36 am",
      com.example.ui.chats.formatLastActive(threeDaysAgoCal.timeInMillis, nowCal.timeInMillis),
    )

    val expectedSameYearDate = java.text.SimpleDateFormat("MMM d", locale).format(twoWeeksAgoSameYearCal.time)
    assertEquals(
      "Active on $expectedSameYearDate",
      com.example.ui.chats.formatLastActive(twoWeeksAgoSameYearCal.timeInMillis, nowCal.timeInMillis),
    )

    val expectedOlderYearDate = java.text.SimpleDateFormat("MMM d, yyyy", locale).format(lastYearCal.time)
    assertEquals(
      "Active on $expectedOlderYearDate",
      com.example.ui.chats.formatLastActive(lastYearCal.timeInMillis, nowCal.timeInMillis),
    )
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun privacy_settings_gate_online_last_active_and_read_receipts_across_viewmodels() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    Dispatchers.setMain(dispatcher)
    try {
      val settingsFlow = MutableStateFlow(
        MioUserSettings(
          showOnlineStatus = true,
          activeNowEnabled = true,
          lastActiveEnabled = true,
          readReceiptsEnabled = false,
        )
      )
      val store = object : UserSettingsStore {
        override val settings: Flow<MioUserSettings> = settingsFlow
      }
      val partnerIncoming = ChatMessage(
        id = "m_in_1",
        chatId = "chat_1",
        senderUid = "uid_2",
        recipientUid = "uid_1",
        content = MessageContent.Text("Hello!"),
        status = MessageStatus.DELIVERED,
        timestampMs = 5_000L,
      )
      val threadFlow = MutableStateFlow<ChatThreadPreview?>(
        sampleAcceptedThread().copy(
          lastMessageSenderUid = "uid_1",
          lastMessageStatus = MessageStatus.READ,
          lastMessageTimeMs = 4_000L,
          unreadCount = 1,
          partnerLastReadAtMs = 4_500L,
        )
      )
      val chatsFlow = MutableStateFlow(listOf(threadFlow.value!!))
      val fakeChat = FakeChatService(
        chatFlow = threadFlow,
        chatsFlow = chatsFlow,
        messagesFlow = MutableStateFlow(listOf(partnerIncoming)),
      )
      val fakePresence = FakePresenceService().apply {
        partnerStatus.value = PresenceStatus(state = "online", lastActiveMs = 9_000L)
      }

      val detailVm = ChatDetailViewModel(
        chatService = fakeChat,
        presenceService = fakePresence,
        mipService = FakeMipService(),
        moodFeedbackManager = null,
        preferences = store,
        chatId = "chat_1",
        currentUserId = "uid_1",
      )
      val listVm = ChatListViewModel(
        chatService = fakeChat,
        presenceService = fakePresence,
        preferences = store,
        currentUserId = "uid_1",
      )
      val profileVm = OtherUserProfileViewModel(
        publicProfileService = FakePublicProfileService(),
        momentsService = FakeMomentsService(),
        chatService = fakeChat,
        presenceService = fakePresence,
        myProfile = UserProfile(uid = "uid_1", username = "me", displayName = "Me", publicKey = "mypub"),
        targetUid = "uid_2",
        fallbackUsername = "partner",
        fallbackDisplayName = "Partner",
        preferences = store,
      )

      val jobs = listOf(
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { detailVm.chatState.collect() },
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { detailVm.messagesState.collect() },
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { listVm.chatsState.collect() },
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { profileVm.uiState.collect() },
      )
      advanceUntilIdle()

      // When readReceiptsEnabled=false: markChatAsRead receives sendReadReceipt=false, and ChatList masks READ -> DELIVERED
      assertEquals(listOf(false), fakeChat.markReadReceiptFlags)
      val listPreviewMasked = (listVm.chatsState.value as UiState.Success).data.single()
      assertEquals(MessageStatus.DELIVERED, listPreviewMasked.lastMessageStatus)
      assertTrue(listPreviewMasked.partnerOnline)
      assertEquals(9_000L, listPreviewMasked.partnerLastActiveMs)

      // Disabling activeNowEnabled hides online status across all 3 ViewModels while keeping lastActiveMs
      settingsFlow.value = settingsFlow.value.copy(activeNowEnabled = false, showOnlineStatus = false)
      advanceUntilIdle()
      assertFalse((detailVm.chatState.value as UiState.Success).data!!.partnerOnline)
      assertEquals(9_000L, (detailVm.chatState.value as UiState.Success).data!!.partnerLastActiveMs)
      assertFalse((listVm.chatsState.value as UiState.Success).data.single().partnerOnline)
      assertEquals(9_000L, (listVm.chatsState.value as UiState.Success).data.single().partnerLastActiveMs)
      assertFalse(profileVm.uiState.value.isOnline)
      assertEquals(9_000L, profileVm.uiState.value.lastActiveMs)

      // Disabling lastActiveEnabled hides lastActiveMs too
      settingsFlow.value = settingsFlow.value.copy(lastActiveEnabled = false, readReceiptsEnabled = true)
      advanceUntilIdle()
      assertEquals(0L, (detailVm.chatState.value as UiState.Success).data!!.partnerLastActiveMs)
      assertEquals(0L, (listVm.chatsState.value as UiState.Success).data.single().partnerLastActiveMs)
      assertEquals(0L, profileVm.uiState.value.lastActiveMs)
      assertEquals(MessageStatus.READ, (listVm.chatsState.value as UiState.Success).data.single().lastMessageStatus)

      jobs.forEach { it.cancel() }
      advanceTimeBy(5_100L)
      advanceUntilIdle()
    } finally {
      Dispatchers.resetMain()
    }
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun chat_detail_viewmodel_forwards_batch_delivery_and_read_message_ids_for_receipt_sync() {
    val dispatcher = StandardTestDispatcher()
    Dispatchers.setMain(dispatcher)
    try {
      runTest(dispatcher) {
        val threadFlow = MutableStateFlow<ChatThreadPreview?>(
          sampleAcceptedThread().copy(
            lastMessageSenderUid = "uid_1",
            lastMessageStatus = MessageStatus.SENT,
            lastMessageTimeMs = 1_000L,
            partnerLastDeliveredMessageId = "msg_10",
            partnerLastReadMessageId = "",
          )
        )
        val fakeChat = FakeChatService(chatFlow = threadFlow)
        val vm = ChatDetailViewModel(
          chatService = fakeChat,
          presenceService = FakePresenceService(),
          mipService = FakeMipService(),
          moodFeedbackManager = null,
          preferences = object : UserSettingsStore {
            override val settings: Flow<MioUserSettings> = MutableStateFlow(MioUserSettings())
          },
          chatId = "chat_1",
          currentUserId = "uid_1",
        )
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.chatState.collect() }
        advanceUntilIdle()
        assertEquals(listOf("msg_10" to ""), fakeChat.syncedReceiptIds)

        threadFlow.value = threadFlow.value!!.copy(
          lastMessageStatus = MessageStatus.READ,
          partnerLastDeliveredMessageId = "msg_11",
          partnerLastReadMessageId = "msg_11",
        )
        advanceUntilIdle()
        assertEquals(listOf("msg_10" to "", "msg_11" to "msg_11"), fakeChat.syncedReceiptIds)
        job.cancel()
        advanceTimeBy(5_100L)
        advanceUntilIdle()
      }
    } finally {
      Dispatchers.resetMain()
    }
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun chat_detail_viewmodel_marks_incoming_messages_read_as_a_single_batch() {
    val dispatcher = StandardTestDispatcher()
    Dispatchers.setMain(dispatcher)
    try {
      runTest(dispatcher) {
        val threadFlow = MutableStateFlow<ChatThreadPreview?>(
          sampleAcceptedThread().copy(unreadCount = 3)
        )
        val incomingBatch = listOf("in_1", "in_2", "in_3").mapIndexed { idx, id ->
          ChatMessage(
            id = id,
            chatId = "chat_1",
            senderUid = "uid_2",
            recipientUid = "uid_1",
            content = MessageContent.Text("Msg $idx"),
            status = MessageStatus.DELIVERED,
            timestampMs = 1_000L + idx * 100L,
          )
        }
        val fakeChat = FakeChatService(
          chatFlow = threadFlow,
          messagesFlow = MutableStateFlow(incomingBatch),
        )
        val vm = ChatDetailViewModel(
          chatService = fakeChat,
          presenceService = FakePresenceService(),
          mipService = FakeMipService(),
          moodFeedbackManager = null,
          preferences = object : UserSettingsStore {
            override val settings: Flow<MioUserSettings> = MutableStateFlow(MioUserSettings(readReceiptsEnabled = true))
          },
          chatId = "chat_1",
          currentUserId = "uid_1",
        )
        val j1 = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.chatState.collect() }
        val j2 = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.messagesState.collect() }
        advanceUntilIdle()

        assertEquals(1, fakeChat.markReadBatches.size)
        assertEquals(listOf("in_1", "in_2", "in_3"), fakeChat.markReadBatches.single())
        assertEquals(listOf(true), fakeChat.markReadReceiptFlags)
        j1.cancel()
        j2.cancel()
        advanceTimeBy(5_100L)
        advanceUntilIdle()
      }
    } finally {
      Dispatchers.resetMain()
    }
  }

  @Test
  fun resolveMergedPresence_handles_spark_firestore_only_staleness_and_rtdb_merge() {
    val now = 1_000_000L
    val freshFs = com.example.data.remote.FirestorePresenceSnapshot(
      state = "online",
      lastActiveMs = now - 10_000L,
      updatedAtMs = now - 30_000L,
    )
    // Spark-plan case (RTDB denied/null): fresh Firestore heartbeat resolves online with lastActiveMs
    val sparkOnline = com.example.data.remote.resolveMergedPresence(
      rtdbStatus = null,
      fsSnapshot = freshFs,
      nowMs = now,
    )
    assertNotNull(sparkOnline)
    assertTrue(sparkOnline!!.isOnline)
    assertEquals(now - 10_000L, sparkOnline.lastActiveMs)

    // Crashed/killed client whose heartbeat exceeded stale window expires cleanly to offline with lastActive preserved
    val staleFs = freshFs.copy(updatedAtMs = now - com.example.core.config.MioConstants.PRESENCE_ONLINE_STALE_MS - 1_000L)
    val expired = com.example.data.remote.resolveMergedPresence(
      rtdbStatus = null,
      fsSnapshot = staleFs,
      nowMs = now,
    )
    assertNotNull(expired)
    assertFalse(expired!!.isOnline)
    assertEquals(now - 10_000L, expired.lastActiveMs)

    // Privacy toggle lastActiveEnabled=false keeps lastActiveMs at 0 while showing online
    val noLastActiveFs = com.example.data.remote.FirestorePresenceSnapshot(
      state = "online",
      lastActiveMs = 0L,
      updatedAtMs = now - 5_000L,
    )
    val onlineOnly = com.example.data.remote.resolveMergedPresence(
      rtdbStatus = null,
      fsSnapshot = noLastActiveFs,
      nowMs = now,
    )
    assertNotNull(onlineOnly)
    assertTrue(onlineOnly!!.isOnline)
    assertEquals(0L, onlineOnly.lastActiveMs)

    // RTDB onDisconnect offline newer than Firestore write overrides stale online
    val rtdbOfflineNewer = PresenceStatus(
      state = "offline",
      lastActiveMs = now - 2_000L,
    )
    val rtdbOverride = com.example.data.remote.resolveMergedPresence(
      rtdbStatus = rtdbOfflineNewer,
      fsSnapshot = freshFs,
      nowMs = now,
    )
    assertNotNull(rtdbOverride)
    assertFalse(rtdbOverride!!.isOnline)
    assertEquals(now - 2_000L, rtdbOverride.lastActiveMs)
  }

  @Test
  fun computeEffectiveServerNowMs_keeps_live_online_status_when_device_clock_is_far_ahead_of_server() {
    val realServerNow = 1_700_000_000_000L
    val skewedClientNow = realServerNow + 86_400_000L * 240L // +240 days emulator clock skew
    val calibratedOffset = realServerNow - skewedClientNow
    val partnerOnlineFs = com.example.data.remote.FirestorePresenceSnapshot(
      state = "online",
      lastActiveMs = realServerNow - 15_000L,
      updatedAtMs = realServerNow - 15_000L,
    )

    // Without offset calibration, skewed device clock mistakenly marks partner as stale offline
    val uncalibrated = com.example.data.remote.resolveMergedPresence(
      rtdbStatus = null,
      fsSnapshot = partnerOnlineFs,
      nowMs = skewedClientNow,
    )
    assertFalse(uncalibrated!!.isOnline)

    // With calibrated Firestore server clock offset, partner resolves as online cleanly
    val effectiveServerNow = com.example.data.remote.computeEffectiveServerNowMs(
      clientNowMs = skewedClientNow,
      serverClockOffsetMs = calibratedOffset,
      fsSnapshot = partnerOnlineFs,
      lastLiveHeartbeatClientMs = 0L,
    )
    val calibrated = com.example.data.remote.resolveMergedPresence(
      rtdbStatus = null,
      fsSnapshot = partnerOnlineFs,
      nowMs = effectiveServerNow,
    )
    assertNotNull(calibrated)
    assertTrue(calibrated!!.isOnline)
    assertEquals(realServerNow - 15_000L, calibrated.lastActiveMs)

    // Pre-calibration fallback still treats advancing live heartbeat as online
    val liveHeartbeatNow = com.example.data.remote.computeEffectiveServerNowMs(
      clientNowMs = skewedClientNow,
      serverClockOffsetMs = null,
      fsSnapshot = partnerOnlineFs,
      lastLiveHeartbeatClientMs = skewedClientNow - 20_000L,
    )
    val preCalibrationLive = com.example.data.remote.resolveMergedPresence(
      rtdbStatus = null,
      fsSnapshot = partnerOnlineFs,
      nowMs = liveHeartbeatNow,
    )
    assertTrue(preCalibrationLive!!.isOnline)
  }

  private class FakePresenceService : PresenceService {
    val typingWrites = mutableListOf<Boolean>()
    val partnerStatus = MutableStateFlow<PresenceStatus?>(null)
    val partnerTyping = MutableStateFlow(false)
    var lastBoundEnabled: Boolean? = null

    override fun bindPresence(myUid: String, enabled: Boolean) {
      lastBoundEnabled = enabled
    }
    override suspend fun goOfflineAndClear(myUid: String, removeNode: Boolean) {}
    override fun observeUserStatus(uid: String): Flow<PresenceStatus?> = partnerStatus
    override fun observeTyping(chatId: String, partnerUid: String): Flow<Boolean> = partnerTyping
    override suspend fun setTyping(chatId: String, myUid: String, typing: Boolean) {
      typingWrites += typing
    }
  }

  private class FakeChatService(
    private val chatFlow: Flow<ChatThreadPreview?> = flowOf(null),
    private val chatsFlow: Flow<List<ChatThreadPreview>> = flowOf(emptyList()),
    private val messagesFlow: Flow<List<ChatMessage>> = flowOf(emptyList()),
  ) : ChatService {
    val sentBodies = mutableListOf<String>()
    val sentVoicePaths = mutableListOf<String>()
    val clearedChats = mutableListOf<String>()
    val syncedReceiptStatuses = mutableListOf<MessageStatus?>()
    val syncedReceiptIds = mutableListOf<Pair<String, String>>()
    val markReadReceiptFlags = mutableListOf<Boolean>()
    val markReadBatches = mutableListOf<List<String>>()
    val firestoreTypingWrites = mutableListOf<Boolean>()
    val acknowledgedDeliveries = mutableListOf<String>()
    val sentRequestsTo = mutableListOf<String>()

    override fun observeChats(myUid: String): Flow<List<ChatThreadPreview>> = chatsFlow
    override fun observeChat(chatId: String, myUid: String): Flow<ChatThreadPreview?> = chatFlow
    override fun observeMessages(chatId: String, myUid: String, partnerDisplayName: String, partnerPublicKey: String): Flow<List<ChatMessage>> = messagesFlow
    override suspend fun findUserByExactUsername(rawUsername: String, myUid: String): Result<UsernameClaim?> = Result.success(null)
    override suspend fun sendChatRequest(myProfile: UserProfile, target: UsernameClaim): Result<String> {
      sentRequestsTo += target.uid
      return Result.success("chat_1")
    }
    override suspend fun respondToChatRequest(chatId: String, accept: Boolean): Result<Unit> = Result.success(Unit)
    override suspend fun cancelOutgoingRequest(chatId: String): Result<Unit> = Result.success(Unit)
    override suspend fun removeFriendConnection(chatId: String): Result<Unit> = Result.success(Unit)
    override suspend fun sendMessage(chat: ChatThreadPreview, myProfile: UserProfile, content: MessageContent, replyQuote: ReplyQuote?): Result<Unit> {
      when (content) {
        is MessageContent.Text -> sentBodies += content.body
        is MessageContent.Mood -> sentBodies += content.mood.id
        is MessageContent.Voice -> sentVoicePaths += content.filePath
      }
      return Result.success(Unit)
    }
    override suspend fun retryFailedMessage(chat: ChatThreadPreview, myProfile: UserProfile, messageId: String): Result<Unit> = Result.success(Unit)
    override suspend fun setTyping(chatId: String, myUid: String, typing: Boolean) {
      firestoreTypingWrites += typing
    }
    override suspend fun acknowledgeIncomingDelivery(chatId: String, myUid: String, partnerPublicKey: String) {
      acknowledgedDeliveries += chatId
    }
    override suspend fun markChatAsRead(
      chatId: String,
      myUid: String,
      unreadMessageIds: List<String>,
      updateLastMessagePreviewStatus: Boolean,
      sendReadReceipt: Boolean,
    ) {
      markReadReceiptFlags += sendReadReceipt
      markReadBatches += unreadMessageIds
    }
    override suspend fun syncOutgoingReceiptStatus(
      chatId: String,
      myUid: String,
      lastMessageStatus: MessageStatus?,
      lastMessageTimeMs: Long,
      partnerLastReadAtMs: Long,
      partnerRepliedAtMs: Long,
      partnerLastDeliveredMessageId: String,
      partnerLastReadMessageId: String,
    ) {
      syncedReceiptStatuses += lastMessageStatus
      syncedReceiptIds += partnerLastDeliveredMessageId to partnerLastReadMessageId
    }
    override suspend fun toggleReaction(chatId: String, messageId: String, myUid: String, emoji: String): Result<Unit> = Result.success(Unit)
    override suspend fun deleteMessageForMe(chatId: String, messageId: String, myUid: String): Result<Unit> = Result.success(Unit)
    override suspend fun deleteMessageForEveryone(chatId: String, messageId: String, myUid: String): Result<Unit> = Result.success(Unit)
    override suspend fun clearChatMessages(chatId: String, myUid: String): Result<Unit> {
      clearedChats += chatId
      return Result.success(Unit)
    }
    override suspend fun blockUser(chatId: String, myUid: String, partnerUid: String, partnerUsername: String): Result<Unit> = Result.success(Unit)
    override suspend fun unblockUser(chatId: String, myUid: String, partnerUid: String): Result<Unit> = Result.success(Unit)
    override fun observeBlockedUsers(myUid: String): Flow<List<BlockRecord>> = flowOf(emptyList())
    override suspend fun unblockUserRecord(myUid: String, blockedUid: String): Result<Unit> = Result.success(Unit)
    override suspend fun submitReport(myUid: String, reportedUid: String, chatId: String, reason: ReportReason, excerpt: String?): Result<Unit> = Result.success(Unit)
    override suspend fun cleanupExpiredRelayDocs(myUid: String) {}
  }

  private class FakeMipService : MipService {
    override suspend fun sendMipLetter(chat: ChatThreadPreview, myProfile: UserProfile, note: String): Result<Unit> = Result.success(Unit)
    override suspend fun respondToMipLetter(chatId: String, myProfile: UserProfile, partnerUid: String, accept: Boolean): Result<Unit> = Result.success(Unit)
    override suspend fun unlinkMip(chatId: String, myProfile: UserProfile): Result<Unit> = Result.success(Unit)
  }

  private class FakePublicProfileService(
    private val docFlow: Flow<PublicProfileDoc?> = flowOf(null),
  ) : PublicProfileService {
    override fun observePublicProfile(targetUid: String): Flow<PublicProfileDoc?> = docFlow
    override suspend fun fetchPublicProfile(targetUid: String): Result<PublicProfileDoc?> = Result.success(null)
    override suspend fun syncOwnPublicProfile(profile: UserProfile, connectionsCount: Int, activeMipPartnerName: String?) {}
    override suspend fun uploadProfilePhoto(uid: String, jpegBytes: ByteArray): Result<String> = Result.success("https://example.com/p.jpg")
  }

  private class FakeMomentsService(
    private val momentsFlow: Flow<List<MomentItem>> = flowOf(emptyList()),
  ) : MomentsService {
    override fun observeUserMoments(targetUid: String, isOwner: Boolean): Flow<List<MomentItem>> = momentsFlow
    override suspend fun uploadAndCreateMoment(profile: UserProfile, momentId: String, jpegBytes: ByteArray, caption: String): Result<MomentItem> =
      Result.success(
        MomentItem(
          id = momentId,
          authorUid = profile.uid,
          authorUsername = profile.username,
          authorDisplayName = profile.displayName,
          caption = caption,
          createdAtMs = 1_000L,
        )
      )
    override suspend fun deleteMoment(momentId: String, storagePath: String): Result<Unit> = Result.success(Unit)
  }
}
