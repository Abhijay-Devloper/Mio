package com.example.ui.chats

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.config.MioConstants
import com.example.core.config.MioCopy
import com.example.core.media.ImageUploadStage
import com.example.core.media.StoryGallerySaver
import com.example.core.media.WebpImageCompressor
import com.example.data.local.UserSettingsStore
import com.example.data.model.ChatRequestStatus
import com.example.data.model.ChatThreadPreview
import com.example.data.model.MessageContent
import com.example.data.model.MessageStatus
import com.example.data.model.OwnerStoryGroup
import com.example.data.model.PresenceStatus
import com.example.data.model.ReplyQuote
import com.example.data.model.StoryItem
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
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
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
) : ViewModel() {

  private val lastAckedTimestamps = ConcurrentHashMap<String, Long>()
  private val rawLastMessageTimestamps = ConcurrentHashMap<String, Long>()

  init {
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
      chatsState
        .mapNotNull { (it as? UiState.Success)?.data }
        .map { chats ->
          (listOf(currentUserId) + chats.filter {
            it.status == ChatRequestStatus.ACCEPTED && !it.isBlockedAny
          }.map { it.partnerUid }).distinct().sorted()
        }
        .distinctUntilChanged()
        .catch { /* Chat errors are surfaced via chatsState UiState.Error */ }
        .collect { ownerUids ->
          loadStoriesForOwners(ownerUids)
        }
    }
  }

  private val baseChatsFlow = combine(
    chatService.observeChats(currentUserId),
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
    acknowledgePendingDeliveries(adjusted)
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
  ) { chats, overlayMap ->
    val enriched = chats.map { chat ->
      val overlay = overlayMap[chat.chatId]
      if (overlay != null && chat.status == ChatRequestStatus.ACCEPTED && !chat.isBlockedAny) {
        val status = overlay.first
        val typing = overlay.second
        chat.copy(
          partnerTyping = chat.partnerTyping || typing,
          partnerOnline = status?.isOnline == true,
          partnerLastActiveMs = status?.lastActiveMs ?: 0L,
        )
      } else {
        chat.copy(
          partnerTyping = false,
          partnerOnline = false,
          partnerLastActiveMs = 0L,
        )
      }
    }
    UiState.Success(enriched) as UiState<List<ChatThreadPreview>>
  }
    .catch { error ->
      val root = unwrapFirestoreError(error) ?: throw error
      emit(UiState.Error(toHumanMessage(root, "Unable to load conversations.")))
    }
    .stateIn(
      scope = viewModelScope,
      started = SharingStarted.Eagerly,
      initialValue = UiState.Loading,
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

  private val _storyUploadStage = MutableStateFlow(ImageUploadStage.IDLE)
  val storyUploadStage: StateFlow<ImageUploadStage> = _storyUploadStage.asStateFlow()

  private val _storyViewerNotice = MutableStateFlow<String?>(null)
  val storyViewerNotice: StateFlow<String?> = _storyViewerNotice.asStateFlow()

  private var lastKnownOwnerUids: List<String> = listOf(currentUserId)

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

  fun clearStoryViewerNotice() {
    _storyViewerNotice.value = null
  }

  fun refreshStories() {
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
          _storyGroups.value = pruneExpiredGroups(freshGroups, System.currentTimeMillis())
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
    viewModelScope.launch {
      try {
        _storyUploadStage.value = ImageUploadStage.COMPRESSING
        val formatCheck = StoryGallerySaver.validateStoryImageFormat(context, imageUri)
        if (formatCheck.isFailure) {
          _actionMessage.value = formatCheck.exceptionOrNull()?.message ?: MioCopy.STORY_INVALID_FORMAT_ERROR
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
          _actionMessage.value = MioCopy.IMAGE_COMPRESS_ERROR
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
              currentList[ownIdx] = existing.copy(stories = existing.stories + created)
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
            if (saveToGalleryDefault) {
              _actionMessage.value = MioCopy.STORY_SAVED_TO_GALLERY
            }
            onDone()
          }.onFailure { err ->
            _actionMessage.value = toHumanMessage(err, MioCopy.STORY_UPLOAD_ERROR)
          }
        } finally {
          withContext(Dispatchers.IO) { prepared.cleanup() }
          _storyUploadStage.value = ImageUploadStage.IDLE
        }
      } catch (e: Exception) {
        _storyUploadStage.value = ImageUploadStage.IDLE
        _actionMessage.value = toHumanMessage(e, MioCopy.STORY_UPLOAD_ERROR)
      }
    }
  }

  fun toggleStoryLike(story: StoryItem) {
    val service = storiesService ?: return
    val currentGroups = _storyGroups.value
    // Optimistically update UI state while guarding against duplicate UIDs
    val optimisticLikes = if (story.hasLiked(currentUserId)) {
      story.likes.filter { it != currentUserId }
    } else {
      (story.likes + currentUserId).distinct()
    }
    updateStoryInState(story.id) { it.copy(likes = optimisticLikes) }

    viewModelScope.launch {
      service.toggleLike(story.id, currentUserId)
        .onSuccess { confirmedLikes ->
          updateStoryInState(story.id) { it.copy(likes = confirmedLikes) }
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
      chatService.sendMessage(
        chat = targetChat,
        myProfile = myProfile,
        content = MessageContent.Text(cleanText),
        replyQuote = quote,
      ).onSuccess {
        preferences.setChatClearedAt(currentUserId, targetChat.chatId, 0L)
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
}
