package com.example.ui.chats

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.config.MioConstants
import com.example.core.config.MioCopy
import com.example.core.feedback.MoodFeedbackManager
import com.example.core.media.ImageUploadStage
import com.example.core.media.StoryGallerySaver
import com.example.core.media.WebpImageCompressor
import com.example.data.local.UserSettingsStore
import com.example.data.model.ChatListThreadMeta
import com.example.data.model.ChatMuteDuration
import com.example.data.model.ChatReminderPreset
import com.example.data.model.ChatRequestStatus
import com.example.data.model.ChatThreadPreview
import com.example.data.model.MessageContent
import com.example.data.model.MessageStatus
import com.example.data.model.OwnerStoryGroup
import com.example.data.model.PresenceStatus
import com.example.data.model.ReplyQuote
import com.example.data.model.StoryItem
import com.example.data.model.StoryViewRecord
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.model.UsernameClaim
import com.example.data.remote.ChatService
import com.example.data.remote.PresenceService
import com.example.data.remote.StoriesService
import com.example.data.remote.toHumanMessage
import com.example.data.remote.unwrapFirestoreError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

import java.util.concurrent.ConcurrentHashMap

@OptIn(ExperimentalCoroutinesApi::class)
class ChatListViewModel(
  private val chatService: ChatService,
  private val presenceService: PresenceService,
  private val preferences: UserSettingsStore,
  private val currentUserId: String,
  private val storiesService: StoriesService? = null,
  private val moodFeedbackManager: MoodFeedbackManager? = null,
  private val offlineCache: com.example.data.local.OfflineSnapshotCache? = null,
  private val isNetworkOnline: () -> Boolean = { true },
  private val notificationsService: com.example.data.remote.NotificationsService? = null,
) : ViewModel() {

  private val lastAckedTimestamps = ConcurrentHashMap<String, Long>()
  private val lastSyncedReceiptKeys = ConcurrentHashMap<String, String>()
  private val rawLastMessageTimestamps = ConcurrentHashMap<String, Long>()

  @Volatile
  private var lastKnownChats: List<ChatThreadPreview> = emptyList()

  @Volatile
  private var hasEmittedCachedOrLiveChats: Boolean = false

  @Volatile
  private var lastStoryRefreshAtMs: Long = 0L

  private val baseChatsFlow = combine(
    kotlinx.coroutines.flow.flow {
      if (offlineCache != null) {
        val cached = withContext(Dispatchers.IO) {
          offlineCache.loadChats(currentUserId)
        }
        if (cached.isNotEmpty()) {
          lastKnownChats = cached
          hasEmittedCachedOrLiveChats = true
          emit(cached)
        }
      }
      emitAll(
        chatService.observeChats(currentUserId).map { live ->
          hasEmittedCachedOrLiveChats = true
          lastKnownChats = live
          if (offlineCache != null) {
            withContext(Dispatchers.IO) {
              offlineCache.saveChats(currentUserId, live)
            }
          }
          live
        }
      )
    },
    preferences.observeClearedChatTimestamps(currentUserId),
  ) { chats, clearedMap ->
    val adjusted = chats.map { chat ->
      if (chat.lastMessageTimeMs > 0L) {
        rawLastMessageTimestamps[chat.chatId] = chat.lastMessageTimeMs
      }
      val clearedAt = clearedMap[chat.chatId] ?: 0L
      if (
        clearedAt > 0L &&
        chat.status == ChatRequestStatus.ACCEPTED &&
        chat.lastMessageTimeMs <= clearedAt
      ) {
        chat.copy(
          unreadCount = 0,
          lastMessagePreview = MioCopy.EMPTY_THREAD_PREVIEW,
          lastMessageSenderUid = "",
          lastMessageStatus = null,
          lastMessageTimeMs = 0L,
        )
      } else {
        chat
      }
    }
    lastKnownChats = adjusted
    acknowledgePendingDeliveries(adjusted)
    syncOutgoingReceipts(adjusted)
    adjusted
  }

  private val rtdbOverlayFlow = baseChatsFlow
    .map { chats ->
      chats
        .filter { it.status == ChatRequestStatus.ACCEPTED && !it.isBlockedAny }
        .map { it.chatId to it.partnerUid }
        .sortedBy { it.first }
    }
    .distinctUntilChanged()
    .flatMapLatest { activePairs ->
      if (activePairs.isEmpty()) {
        flowOf(emptyMap<String, Pair<PresenceStatus?, Boolean>>())
      } else {
        combine(
          activePairs.map { (chatId, partnerUid) ->
            combine(
              presenceService.observeUserStatus(partnerUid),
              presenceService.observeTyping(chatId, partnerUid),
            ) { status, typing ->
              chatId to (status to typing)
            }
          },
        ) { entries ->
          entries.toMap()
        }
      }
    }

  val chatsState: StateFlow<UiState<List<ChatThreadPreview>>> = combine(
    baseChatsFlow,
    rtdbOverlayFlow,
    preferences.settings,
  ) { chats, overlayMap, userSettings ->
    val allowOnline = userSettings.activeNowEnabled && userSettings.showOnlineStatus
    val allowLastActive = userSettings.lastActiveEnabled
    val allowReadReceipts = userSettings.readReceiptsEnabled
    val enriched = chats.map { chat ->
      val overlay = overlayMap[chat.chatId]
      val effectivePreviewStatus = if (chat.lastMessageSenderUid == currentUserId) {
        when {
          !allowReadReceipts && chat.lastMessageStatus == MessageStatus.READ -> MessageStatus.DELIVERED
          allowReadReceipts &&
            chat.partnerLastReadAtMs > 0L &&
            chat.lastMessageTimeMs > 0L &&
            chat.partnerLastReadAtMs >= chat.lastMessageTimeMs &&
            chat.lastMessageStatus != MessageStatus.FAILED &&
            chat.lastMessageStatus != MessageStatus.SENDING -> MessageStatus.READ
          else -> chat.lastMessageStatus
        }
      } else {
        chat.lastMessageStatus
      }
      if (overlay != null && chat.status == ChatRequestStatus.ACCEPTED && !chat.isBlockedAny) {
        val status = overlay.first
        val typing = overlay.second
        chat.copy(
          partnerTyping = chat.partnerTyping || typing,
          partnerOnline = allowOnline && (status?.isOnline == true),
          partnerLastActiveMs = if (allowLastActive) (status?.lastActiveMs ?: 0L) else 0L,
          lastMessageStatus = effectivePreviewStatus,
        )
      } else {
        chat.copy(
          partnerTyping = false,
          partnerOnline = false,
          partnerLastActiveMs = 0L,
          lastMessageStatus = effectivePreviewStatus,
        )
      }
    }
    UiState.Success(enriched) as UiState<List<ChatThreadPreview>>
  }
    .catch { error ->
      val root = unwrapFirestoreError(error) ?: throw error
      if (hasEmittedCachedOrLiveChats || com.example.data.remote.isOfflineOrNetworkError(root)) {
        emit(UiState.Success(lastKnownChats))
      } else {
        emit(UiState.Error(toHumanMessage(root, "Unable to load conversations.")))
      }
    }
    .stateIn(
      scope = viewModelScope,
      started = SharingStarted.Eagerly,
      initialValue = UiState.Success(emptyList()),
    )

  private val _searchResult = MutableStateFlow<UsernameClaim?>(null)
  val searchResult: StateFlow<UsernameClaim?> = _searchResult.asStateFlow()

  private val _searchError = MutableStateFlow<String?>(null)
  val searchError: StateFlow<String?> = _searchError.asStateFlow()

  private val _isSearching = MutableStateFlow(false)
  val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

  private val _actionMessage = MutableStateFlow<String?>(null)
  val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

  private val _storyGroups = MutableStateFlow<List<OwnerStoryGroup>>(emptyList())
  val storyGroups: StateFlow<List<OwnerStoryGroup>> = _storyGroups.asStateFlow()

  private val _storyViews = MutableStateFlow<Map<String, Set<String>>>(emptyMap())
  val storyViews: StateFlow<Map<String, Set<String>>> = _storyViews.asStateFlow()

  private val _storyViewRecords = MutableStateFlow<Map<String, List<StoryViewRecord>>>(emptyMap())
  val storyViewRecords: StateFlow<Map<String, List<StoryViewRecord>>> = _storyViewRecords.asStateFlow()

  private val _storyViewerProfiles = MutableStateFlow<Map<String, UserProfile>>(emptyMap())
  val storyViewerProfiles: StateFlow<Map<String, UserProfile>> = _storyViewerProfiles.asStateFlow()

  private val _storyUploadStage = MutableStateFlow(ImageUploadStage.IDLE)
  val storyUploadStage: StateFlow<ImageUploadStage> = _storyUploadStage.asStateFlow()

  private val _storyUploadError = MutableStateFlow<String?>(null)
  val storyUploadError: StateFlow<String?> = _storyUploadError.asStateFlow()

  private val _storyViewerNotice = MutableStateFlow<String?>(null)
  val storyViewerNotice: StateFlow<String?> = _storyViewerNotice.asStateFlow()

  private val storyRefreshTrigger = MutableStateFlow(0)

  private val _storyToastMessage = MutableStateFlow<String?>(null)
  val storyToastMessage: StateFlow<String?> = _storyToastMessage.asStateFlow()

  val chatMetaMap: StateFlow<Map<String, ChatListThreadMeta>> = combine(
    preferences.observePinnedChatIds(currentUserId),
    preferences.observeManualUnreadChatIds(currentUserId),
    preferences.observeMutedMessagesMap(currentUserId),
    preferences.observeMutedCallsMap(currentUserId),
    preferences.observeChatRemindersMap(currentUserId),
  ) { pinnedIds, unreadIds, mutedMsgs, mutedCalls, reminders ->
    val allIds = pinnedIds + unreadIds + mutedMsgs.keys + mutedCalls.keys + reminders.keys
    allIds.associateWith { id ->
      ChatListThreadMeta(
        isPinned = id in pinnedIds,
        isMarkedUnread = id in unreadIds,
        messagesMutedUntilMs = mutedMsgs[id] ?: 0L,
        callsMutedUntilMs = mutedCalls[id] ?: 0L,
        reminderAtMs = reminders[id] ?: 0L,
      )
    }
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.Eagerly,
    initialValue = emptyMap(),
  )

  private var activeStoryObserverJob: Job? = null
  private val ownStoryViewsJobs = ConcurrentHashMap<String, Job>()
  private var lastKnownOwnerUids: List<String> = listOf(currentUserId)

  init {
    if (offlineCache != null) {
      viewModelScope.launch(Dispatchers.IO) {
        val cachedStories = pruneExpiredGroups(
          offlineCache.loadStories(currentUserId),
          System.currentTimeMillis(),
        )
        if (cachedStories.isNotEmpty() && _storyGroups.value.isEmpty()) {
          _storyGroups.value = cachedStories
        }
      }
    }
    viewModelScope.launch {
      try {
        chatService.cleanupExpiredRelayDocs(currentUserId)
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        // Best-effort relay cleanup must never crash startup
      }
    }
    viewModelScope.launch {
      val storyOwnerUidsFlow = chatsState
        .mapNotNull { (it as? UiState.Success)?.data }
        .map { chats ->
          (listOf(currentUserId) + chats.filter {
            it.status == ChatRequestStatus.ACCEPTED && !it.isBlockedAny
          }.map { it.partnerUid }).distinct().sorted()
        }
        .distinctUntilChanged()

      combine(storyOwnerUidsFlow, storyRefreshTrigger) { ownerUids, _ -> ownerUids }
        .flatMapLatest { ownerUids ->
          lastKnownOwnerUids = ownerUids
          val service = storiesService ?: return@flatMapLatest flowOf(emptyList())
          service.observeActiveStoriesForOwners(ownerUids, currentUserId)
            .catch { /* Never crash main scope if stories listener fails */ }
        }
        .collect { freshGroups ->
          val nowMs = System.currentTimeMillis()
          val pruned = pruneExpiredGroups(freshGroups, nowMs)
          if (pruned.isEmpty() && _storyGroups.value.isNotEmpty() && !isNetworkOnline()) {
            _storyGroups.value = pruneExpiredGroups(_storyGroups.value, nowMs)
          } else {
            _storyGroups.value = pruned
            if (offlineCache != null) {
              withContext(Dispatchers.IO) {
                offlineCache.saveStories(currentUserId, pruned)
              }
            }
          }
          syncOwnStoryViewsObservers(_storyGroups.value)
        }
    }
  }

  private fun syncOwnStoryViewsObservers(groups: List<OwnerStoryGroup>) {
    val service = storiesService ?: return
    val ownStories = groups.firstOrNull { it.ownerUid == currentUserId }?.stories.orEmpty()
    val activeIds = ownStories.map { it.id }.toSet()

    val toRemove = ownStoryViewsJobs.keys.filter { it !in activeIds }
    for (staleId in toRemove) {
      ownStoryViewsJobs.remove(staleId)?.cancel()
    }

    for (story in ownStories) {
      if (story.likes.isNotEmpty()) {
        resolveMissingViewerProfiles(story.likes.filter { it != currentUserId })
      }
      if (ownStoryViewsJobs.containsKey(story.id)) continue
      ownStoryViewsJobs[story.id] = viewModelScope.launch {
        service.observeStoryViews(story.id, story.ownerUid, currentUserId)
          .catch { /* Fallback gracefully on permission issues */ }
          .collect { records ->
            val currentRecords = _storyViewRecords.value.toMutableMap()
            currentRecords[story.id] = records
            _storyViewRecords.value = currentRecords

            if (records.isNotEmpty()) {
              val currentViews = _storyViews.value.toMutableMap()
              val existing = currentViews[story.id] ?: emptySet()
              currentViews[story.id] = existing + records.map { it.viewerUid }
              _storyViews.value = currentViews

              val missingAvatarUids = records
                .filter { it.viewerAvatarUrl.isBlank() }
                .map { it.viewerUid }
              if (missingAvatarUids.isNotEmpty()) {
                resolveMissingViewerProfiles(missingAvatarUids)
              }
            }
          }
      }
    }
  }

  private fun resolveMissingViewerProfiles(uids: List<String>) {
    val service = storiesService ?: return
    val existing = _storyViewerProfiles.value
    val missing = uids
      .filter { it.isNotBlank() && it != currentUserId && !existing.containsKey(it) }
      .distinct()
    if (missing.isEmpty()) return

    viewModelScope.launch {
      runCatching { service.fetchViewerProfiles(missing) }
        .onSuccess { fetched ->
          if (fetched.isNotEmpty()) {
            _storyViewerProfiles.value = _storyViewerProfiles.value + fetched
          }
        }
    }
  }

  fun observeActiveStory(story: StoryItem?) {
    activeStoryObserverJob?.cancel()
    if (story == null) return
    val service = storiesService ?: return

    activeStoryObserverJob = viewModelScope.launch {
      service.observeStory(story.id)
        .catch { /* Keep latest state if listener closes */ }
        .collect { fresh ->
          if (fresh != null) {
            updateStoryInState(fresh.id) { fresh }
            if (fresh.ownerUid == currentUserId && fresh.likes.isNotEmpty()) {
              resolveMissingViewerProfiles(fresh.likes)
            }
          }
        }
    }

    if (story.ownerUid == currentUserId) {
      syncOwnStoryViewsObservers(_storyGroups.value)
    }
  }

  fun recordStoryView(story: StoryItem, viewerProfile: UserProfile) {
    val storyId = story.id
    val viewerUid = viewerProfile.uid
    if (storyId.isBlank() || viewerUid.isBlank() || story.ownerUid == viewerUid) return

    val current = _storyViews.value.toMutableMap()
    val existing = current[storyId] ?: emptySet()
    if (!existing.contains(viewerUid)) {
      current[storyId] = existing + viewerUid
      _storyViews.value = current
    }

    val service = storiesService ?: return
    viewModelScope.launch {
      service.recordStoryView(story, viewerProfile)
    }
  }

  fun clearSearch() {
    _searchResult.value = null
    _searchError.value = null
  }

  fun clearActionMessage() {
    _actionMessage.value = null
  }

  fun showActionMessage(message: String) {
    _actionMessage.value = message
  }

  fun clearStoryToast() {
    _storyToastMessage.value = null
  }

  fun showStoryToast(message: String) {
    _storyToastMessage.value = message
  }

  fun clearStoryViewerNotice() {
    _storyViewerNotice.value = null
  }

  fun clearStoryUploadError() {
    _storyUploadError.value = null
  }

  fun refreshStories(force: Boolean = false) {
    val now = System.currentTimeMillis()
    _storyGroups.value = pruneExpiredGroups(_storyGroups.value, now)
    if (!isNetworkOnline()) return
    if (!force && (now - lastStoryRefreshAtMs) < 3_000L) return
    lastStoryRefreshAtMs = now
    storyRefreshTrigger.value += 1
    viewModelScope.launch {
      loadStoriesForOwners(lastKnownOwnerUids)
    }
  }

  private suspend fun loadStoriesForOwners(ownerUids: List<String>) {
    lastKnownOwnerUids = ownerUids
    val service = storiesService ?: return
    val nowMs = System.currentTimeMillis()
    // Immediately prune locally expired items before fetching fresh ones
    _storyGroups.value = pruneExpiredGroups(_storyGroups.value, nowMs)
    try {
      service.fetchActiveStoriesForOwners(ownerUids, currentUserId)
        .onSuccess { freshGroups ->
          val pruned = pruneExpiredGroups(freshGroups, System.currentTimeMillis())
          _storyGroups.value = pruned
          if (offlineCache != null) {
            withContext(Dispatchers.IO) {
              offlineCache.saveStories(currentUserId, pruned)
            }
          }
          syncOwnStoryViewsObservers(pruned)
        }
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      // Never crash main scope if stories query fails
    }
  }

  private fun pruneExpiredGroups(
    groups: List<OwnerStoryGroup>,
    nowMs: Long,
  ): List<OwnerStoryGroup> {
    return groups.mapNotNull { group ->
      val active = group.stories.filter { !it.isExpired(nowMs) }
      if (active.isEmpty()) null else group.copy(stories = active)
    }
  }

  fun postStory(
    context: Context,
    imageUri: Uri,
    myProfile: UserProfile,
    saveToGalleryDefault: Boolean,
    onDone: () -> Unit,
  ) {
    val service = storiesService ?: return
    if (_storyUploadStage.value != ImageUploadStage.IDLE) return
    _storyUploadError.value = null
    viewModelScope.launch {
      try {
        _storyUploadStage.value = ImageUploadStage.COMPRESSING
        val formatCheck = StoryGallerySaver.validateStoryImageFormat(context, imageUri)
        if (formatCheck.isFailure) {
          _storyUploadError.value = MioCopy.STORY_INVALID_FORMAT_ERROR
          _storyUploadStage.value = ImageUploadStage.IDLE
          return@launch
        }

        val storyId = UUID.randomUUID().toString().replace("-", "")
        val prepResult = WebpImageCompressor.prepareForUpload(
          context = context,
          uri = imageUri,
          baseFileName = "story_$storyId",
          maxEdgePx = MioConstants.STORY_IMAGE_MAX_DIM,
        )
        if (prepResult.isFailure) {
          _storyUploadError.value = prepResult.exceptionOrNull()?.let {
            toHumanMessage(it, MioCopy.IMAGE_COMPRESS_ERROR)
          } ?: MioCopy.IMAGE_COMPRESS_ERROR
          _storyUploadStage.value = ImageUploadStage.IDLE
          return@launch
        }

        val prepared = prepResult.getOrThrow()
        try {
          if (saveToGalleryDefault) {
            StoryGallerySaver.saveStoryToGallery(
              context = context,
              sourceFile = prepared.file,
              baseName = "mio_story_$storyId",
              mimeType = prepared.mimeType,
            )
          }

          _storyUploadStage.value = ImageUploadStage.UPLOADING
          val createResult = service.createStoryFromFile(
            profile = myProfile,
            storyId = storyId,
            file = prepared.file,
            fileName = prepared.uploadFileName,
            mimeType = prepared.mimeType,
          )
          createResult.onSuccess { created ->
            val currentList = _storyGroups.value.toMutableList()
            val ownIdx = currentList.indexOfFirst { it.ownerUid == currentUserId }
            if (ownIdx >= 0) {
              val existing = currentList[ownIdx]
              val updatedStories = (existing.stories.filterNot { it.id == created.id } + created)
                .sortedBy { it.createdAtMs }
              currentList[ownIdx] = existing.copy(stories = updatedStories)
            } else {
              currentList.add(
                0,
                OwnerStoryGroup(
                  ownerUid = myProfile.uid,
                  ownerUsername = myProfile.username,
                  ownerDisplayName = myProfile.displayName.ifBlank { myProfile.username },
                  ownerAvatarUrl = myProfile.resolvedAvatarUrl(),
                  stories = listOf(created),
                )
              )
            }
            _storyGroups.value = currentList
            syncOwnStoryViewsObservers(currentList)
            _storyUploadError.value = null
            _storyToastMessage.value = if (saveToGalleryDefault) "Shared and saved." else "Shared !"
            onDone()
          }.onFailure { err ->
            _storyUploadError.value = toHumanMessage(err, MioCopy.STORY_UPLOAD_ERROR)
          }
        } finally {
          withContext(Dispatchers.IO) { prepared.cleanup() }
          _storyUploadStage.value = ImageUploadStage.IDLE
        }
      } catch (e: CancellationException) {
        _storyUploadStage.value = ImageUploadStage.IDLE
        throw e
      } catch (e: Exception) {
        _storyUploadStage.value = ImageUploadStage.IDLE
        _storyUploadError.value = toHumanMessage(e, MioCopy.STORY_UPLOAD_ERROR)
      }
    }
  }

  fun toggleStoryLike(story: StoryItem, actorProfile: UserProfile? = null) {
    if (story.ownerUid == currentUserId) return
    val service = storiesService ?: return
    val currentGroups = _storyGroups.value
    val wasLiked = story.hasLiked(currentUserId)
    // Optimistically update UI state while guarding against duplicate UIDs
    val optimisticLikes = if (wasLiked) {
      story.likes.filter { it != currentUserId }
    } else {
      (story.likes + currentUserId).distinct()
    }
    updateStoryInState(story.id) { it.copy(likes = optimisticLikes) }

    viewModelScope.launch {
      service.toggleLike(story.id, currentUserId)
        .onSuccess { confirmedLikes ->
          updateStoryInState(story.id) { it.copy(likes = confirmedLikes) }
          val isNowLiked = currentUserId in confirmedLikes
          val notifService = notificationsService
          if (notifService != null && actorProfile != null) {
            if (isNowLiked && !wasLiked) {
              notifService.createStoryLikeNotification(story, actorProfile)
            } else if (!isNowLiked && wasLiked) {
              notifService.removeStoryLikeNotification(story.id, story.ownerUid, actorProfile.uid)
            }
          }
        }
        .onFailure { err ->
          _storyGroups.value = currentGroups
          _storyViewerNotice.value = toHumanMessage(err, "Could not update story like.")
        }
    }
  }

  fun deleteStory(story: StoryItem) {
    val service = storiesService ?: return
    // 1. Immediately hide from UI state
    removeStoryFromState(story.id)
    // 2. Delete from Firestore + Vercel/Cloudinary
    viewModelScope.launch {
      service.deleteStory(story, currentUserId)
        .onFailure { err ->
          _actionMessage.value = toHumanMessage(err, "Could not erase story completely.")
        }
    }
  }

  fun replyToStory(
    story: StoryItem,
    myProfile: UserProfile,
    replyText: String,
  ) {
    val cleanText = replyText.trim()
    if (cleanText.isEmpty()) return
    val allChats = (chatsState.value as? UiState.Success)?.data.orEmpty()
    val targetChat = allChats.firstOrNull {
      it.partnerUid == story.ownerUid && it.status == ChatRequestStatus.ACCEPTED && !it.isBlockedAny
    }
    if (targetChat == null) {
      _storyViewerNotice.value = MioCopy.STORY_REPLY_UNAVAILABLE
      return
    }
    val quote = ReplyQuote(
      messageId = "story_${story.id}",
      senderName = story.ownerDisplayName.ifBlank { story.ownerUsername },
      snippet = MioCopy.STORY_REPLY_PREFIX,
      storyId = story.id,
      storyImageUrl = story.imageUrl,
    )
    viewModelScope.launch {
      moodFeedbackManager?.let { manager ->
        val prefs = runCatching { preferences.settings.first() }
          .getOrDefault(com.example.data.local.MioUserSettings())
        manager.playMessageSentFeedback(
          hapticsEnabled = prefs.hapticsEnabled,
          soundsEnabled = prefs.soundsEnabled,
        )
      }
      chatService.sendMessage(
        chat = targetChat,
        myProfile = myProfile,
        content = MessageContent.Text(cleanText),
        replyQuote = quote,
      ).onSuccess {
        preferences.setChatClearedAt(currentUserId, targetChat.chatId, 0L)
        notificationsService?.createStoryCommentNotification(
          story = story,
          actor = myProfile,
          chatId = targetChat.chatId,
          commentText = cleanText,
        )
        _storyViewerNotice.value = MioCopy.STORY_REPLY_SENT
      }.onFailure { err ->
        _storyViewerNotice.value = toHumanMessage(err, "Could not send story reply.")
      }
    }
  }

  private fun updateStoryInState(storyId: String, transform: (StoryItem) -> StoryItem) {
    _storyGroups.value = _storyGroups.value.map { group ->
      val updatedStories = group.stories.map { story ->
        if (story.id == storyId) transform(story) else story
      }
      group.copy(stories = updatedStories)
    }
  }

  private fun removeStoryFromState(storyId: String) {
    ownStoryViewsJobs.remove(storyId)?.cancel()
    _storyGroups.value = _storyGroups.value.mapNotNull { group ->
      val remaining = group.stories.filter { it.id != storyId }
      if (remaining.isEmpty()) null else group.copy(stories = remaining)
    }
  }

  fun searchExactUsername(query: String) {
    viewModelScope.launch {
      _isSearching.value = true
      _searchError.value = null
      _searchResult.value = null
      val res = chatService.findUserByExactUsername(query, currentUserId)
      res.onSuccess { found ->
        if (found == null) {
          _searchError.value = MioCopy.SEARCH_NEUTRAL_NOT_FOUND
        } else {
          _searchResult.value = found
        }
      }.onFailure { err ->
        _searchError.value = toHumanMessage(err, "Search failed. Please try again.")
      }
      _isSearching.value = false
    }
  }

  fun sendChatRequest(myProfile: UserProfile, target: UsernameClaim, onCreated: (String) -> Unit) {
    viewModelScope.launch {
      val res = chatService.sendChatRequest(myProfile, target)
      res.onSuccess { chatId ->
        clearSearch()
        onCreated(chatId)
      }.onFailure { err ->
        _actionMessage.value = toHumanMessage(err, "Could not send chat invitation.")
      }
    }
  }

  fun respondToRequest(chatId: String, accept: Boolean) {
    viewModelScope.launch {
      chatService.respondToChatRequest(chatId, accept)
        .onFailure { err ->
          _actionMessage.value = toHumanMessage(err, "Could not update invitation.")
        }
    }
  }

  fun clearChatHistory(chat: ChatThreadPreview) {
    viewModelScope.launch {
      val rawServerTs = rawLastMessageTimestamps[chat.chatId] ?: 0L
      val watermark = maxOf(chat.lastMessageTimeMs, rawServerTs, 1L)
      preferences.advanceChatClearedAt(currentUserId, chat.chatId, watermark)
      lastAckedTimestamps.remove(chat.chatId)
      chatService.clearChatMessages(chat.chatId, currentUserId)
        .onSuccess {
          // Deleted after confirmation without displaying banner message
        }
        .onFailure { err ->
          _actionMessage.value = toHumanMessage(err, "Could not delete chat history.")
        }
    }
  }

  fun togglePinChat(chatId: String) {
    viewModelScope.launch {
      preferences.togglePinnedChat(currentUserId, chatId)
    }
  }

  fun toggleManualUnread(chatId: String, currentlyMarkedUnread: Boolean) {
    viewModelScope.launch {
      preferences.setManualUnreadChat(currentUserId, chatId, !currentlyMarkedUnread)
    }
  }

  fun clearManualUnreadOnOpen(chatId: String) {
    val isMarked = chatMetaMap.value[chatId]?.isMarkedUnread == true
    if (!isMarked) return
    viewModelScope.launch {
      preferences.setManualUnreadChat(currentUserId, chatId, false)
    }
  }

  fun muteChatMessages(chatId: String, duration: ChatMuteDuration) {
    viewModelScope.launch {
      preferences.setChatMessagesMutedUntil(currentUserId, chatId, duration.computeUntilMs())
    }
  }

  fun unmuteChatMessages(chatId: String) {
    viewModelScope.launch {
      preferences.setChatMessagesMutedUntil(currentUserId, chatId, 0L)
    }
  }

  fun muteChatCalls(chatId: String, duration: ChatMuteDuration) {
    viewModelScope.launch {
      preferences.setChatCallsMutedUntil(currentUserId, chatId, duration.computeUntilMs())
      _actionMessage.value = MioCopy.CHAT_MUTED_CALLS_NOTICE
    }
  }

  fun unmuteChatCalls(chatId: String) {
    viewModelScope.launch {
      preferences.setChatCallsMutedUntil(currentUserId, chatId, 0L)
      _actionMessage.value = MioCopy.CHAT_UNMUTED_CALLS_NOTICE
    }
  }

  fun setChatReminder(chatId: String, preset: ChatReminderPreset) {
    viewModelScope.launch {
      preferences.setChatReminderAt(currentUserId, chatId, preset.computeAtMs())
      _actionMessage.value = MioCopy.CHAT_REMINDER_SET_NOTICE
    }
  }

  fun clearChatReminder(chatId: String) {
    viewModelScope.launch {
      preferences.setChatReminderAt(currentUserId, chatId, 0L)
      _actionMessage.value = MioCopy.CHAT_REMINDER_CLEARED_NOTICE
    }
  }

  private fun acknowledgePendingDeliveries(chats: List<ChatThreadPreview>) {
    for (chat in chats) {
      val needsDeliveryAck = chat.status == ChatRequestStatus.ACCEPTED &&
        !chat.isBlockedAny &&
        chat.unreadCount > 0 &&
        chat.lastMessageSenderUid.isNotBlank() &&
        chat.lastMessageSenderUid != currentUserId &&
        chat.lastMessageStatus == MessageStatus.SENT
      if (!needsDeliveryAck) continue

      val ackKey = maxOf(chat.lastMessageTimeMs, 1L)
      val prevAcked = lastAckedTimestamps[chat.chatId] ?: 0L
      if (ackKey > prevAcked) {
        lastAckedTimestamps[chat.chatId] = ackKey
        viewModelScope.launch {
          chatService.acknowledgeIncomingDelivery(
            chatId = chat.chatId,
            myUid = currentUserId,
            partnerPublicKey = chat.partnerPublicKey,
          )
        }
      }
    }
  }

  private fun syncOutgoingReceipts(chats: List<ChatThreadPreview>) {
    for (chat in chats) {
      if (chat.status != ChatRequestStatus.ACCEPTED || chat.isBlockedAny) continue
      val isMine = chat.lastMessageSenderUid == currentUserId
      val effectiveStatus = if (isMine) chat.lastMessageStatus else null
      val partnerRepliedAtMs = if (chat.lastMessageSenderUid.isNotBlank() && !isMine) {
        chat.lastMessageTimeMs
      } else {
        0L
      }
      val shouldSync = (isMine && (effectiveStatus == MessageStatus.DELIVERED || effectiveStatus == MessageStatus.READ)) ||
        chat.partnerLastReadAtMs > 0L ||
        partnerRepliedAtMs > 0L
      if (!shouldSync) continue

      val syncKey = "${effectiveStatus?.wire.orEmpty()}_${chat.lastMessageTimeMs}_${chat.partnerLastReadAtMs}_$partnerRepliedAtMs"
      if (lastSyncedReceiptKeys[chat.chatId] != syncKey) {
        lastSyncedReceiptKeys[chat.chatId] = syncKey
        viewModelScope.launch {
          chatService.syncOutgoingReceiptStatus(
            chatId = chat.chatId,
            myUid = currentUserId,
            lastMessageStatus = effectiveStatus,
            lastMessageTimeMs = chat.lastMessageTimeMs,
            partnerLastReadAtMs = chat.partnerLastReadAtMs,
            partnerRepliedAtMs = partnerRepliedAtMs,
          )
        }
      }
    }
  }
}
