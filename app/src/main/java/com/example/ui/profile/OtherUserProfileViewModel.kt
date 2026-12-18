package com.example.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.config.MioConstants
import com.example.core.config.MioCopy
import com.example.data.local.MioUserSettings
import com.example.data.local.UserSettingsStore
import com.example.data.model.ChatRequestStatus
import com.example.data.model.ChatThreadPreview
import com.example.data.model.FriendConnectionStatus
import com.example.data.model.MomentItem
import com.example.data.model.PublicProfileDoc
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.model.UsernameClaim
import com.example.data.remote.ChatService
import com.example.data.remote.MomentsService
import com.example.data.remote.PresenceService
import com.example.data.remote.PublicProfileService
import com.example.data.remote.toHumanMessage
import com.example.data.remote.unwrapFirestoreError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ResolvedPublicProfile(
  val uid: String,
  val username: String,
  val displayName: String,
  val bio: String,
  val category: String = "",
  val avatarUrl: String,
  val bannerUrl: String = "",
  val publicKey: String,
  val connectionsCount: Int,
  val mipActive: Boolean,
  val mipPartnerName: String,
  val isPrivate: Boolean,
)

data class OtherUserProfileUiState(
  val profileState: UiState<ResolvedPublicProfile> = UiState.Loading,
  val momentsState: UiState<List<MomentItem>> = UiState.Loading,
  val connectionStatus: FriendConnectionStatus = FriendConnectionStatus.NONE,
  val chatId: String = "",
  val isOnline: Boolean = false,
  val lastActiveMs: Long = 0L,
  val blockedByMe: Boolean = false,
  val isFriendActionInFlight: Boolean = false,
  val actionError: String? = null,
  val isPrivateAccount: Boolean = false,
  val isMomentsLocked: Boolean = false,
  val momentsLockedReason: String? = null,
)


@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class OtherUserProfileViewModel(
  private val publicProfileService: PublicProfileService,
  private val momentsService: MomentsService,
  private val chatService: ChatService,
  private val presenceService: PresenceService,
  private val myProfile: UserProfile,
  private val targetUid: String,
  private val fallbackUsername: String = "",
  private val fallbackDisplayName: String = "",
  private val preferences: UserSettingsStore? = null,
) : ViewModel() {

  private val pairChatId: String = if (targetUid.isNotBlank() && myProfile.uid.isNotBlank()) {
    val sorted = listOf(myProfile.uid, targetUid).sorted()
    "${sorted[0]}_${sorted[1]}"
  } else {
    ""
  }

  private val profileReloadTrigger = MutableStateFlow(0)
  private val momentsReloadTrigger = MutableStateFlow(0)
  private val isActionInFlight = MutableStateFlow(false)
  private val actionError = MutableStateFlow<String?>(null)

  private val publicProfileFlow: StateFlow<UiState<PublicProfileDoc?>> = profileReloadTrigger
    .flatMapLatest {
      publicProfileService.observePublicProfile(targetUid)
        .map<PublicProfileDoc?, UiState<PublicProfileDoc?>> { doc -> UiState.Success(doc) }
        .catch { err ->
          val root = unwrapFirestoreError(err)
          emit(
            UiState.Error(
              toHumanMessage(root ?: err, MioCopy.OTHER_PROFILE_UNAVAILABLE)
            )
          )
        }
    }
    .stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000L),
      initialValue = UiState.Loading,
    )

  private val momentsFlow: StateFlow<UiState<List<MomentItem>>> = momentsReloadTrigger
    .flatMapLatest {
      momentsService.observeUserMoments(
        targetUid = targetUid,
        isOwner = targetUid == myProfile.uid,
      )
        .map<List<MomentItem>, UiState<List<MomentItem>>> { items -> UiState.Success(items) }
        .catch { err ->
          val root = unwrapFirestoreError(err)
          emit(
            UiState.Error(
              toHumanMessage(root ?: err, "Unable to load moments right now.")
            )
          )
        }
    }
    .stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000L),
      initialValue = UiState.Loading,
    )

  private val chatFlow: StateFlow<ChatThreadPreview?> = if (pairChatId.isNotBlank() && targetUid != myProfile.uid) {
    chatService.observeChat(pairChatId, myProfile.uid)
      .catch { emit(null) }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = null,
      )
  } else {
    MutableStateFlow<ChatThreadPreview?>(null)
  }

  private val presenceFlow = if (targetUid.isNotBlank() && MioConstants.SAFE_ID_REGEX.matches(targetUid)) {
    if (targetUid == myProfile.uid) {
      presenceService.observeUserStatus(targetUid)
    } else {
      chatFlow
        .map { chat ->
          chat != null && chat.status == ChatRequestStatus.ACCEPTED && !chat.isBlockedAny
        }
        .distinctUntilChanged()
        .flatMapLatest { isFriend ->
          if (isFriend) presenceService.observeUserStatus(targetUid) else flowOf(null)
        }
    }
      .catch { emit(null) }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = null,
      )
  } else {
    flowOf(null)
  }

  private val settingsFlow = (preferences?.settings ?: flowOf(MioUserSettings()))
    .catch { emit(MioUserSettings()) }

  val uiState: StateFlow<OtherUserProfileUiState> = combine(
    publicProfileFlow,
    momentsFlow,
    chatFlow,
    combine(presenceFlow, settingsFlow) { presence, userSettings -> presence to userSettings },
    combine(isActionInFlight, actionError) { inFlight, err -> inFlight to err },
  ) { pubState, momState, chat, (presence, userSettings), (inFlight, err) ->
    val connectionStatus = deriveConnectionStatus(chat, myProfile.uid)
    val resolvedProfileState: UiState<ResolvedPublicProfile> = when (pubState) {
      is UiState.Loading -> UiState.Loading
      is UiState.Error -> {
        // If we already have verified chat/navigation fallback details and it's not blocked, render gracefully or show error if unknown
        if (chat != null && !chat.isBlockedAny) {
          UiState.Success(
            ResolvedPublicProfile(
              uid = targetUid,
              username = chat.partnerUsername,
              displayName = chat.partnerDisplayName,
              bio = "",
              avatarUrl = "",
              publicKey = chat.partnerPublicKey,
              connectionsCount = 1,
              mipActive = chat.isMipActive,
              mipPartnerName = if (chat.isMipActive) myProfile.displayName else "",
              isPrivate = false,
            )
          )
        } else {
          pubState
        }
      }
      is UiState.Success -> {
        val doc = pubState.data
        if (doc != null) {
          ResolvedPublicProfile(
            uid = doc.uid.ifBlank { targetUid },
            username = doc.username.ifBlank { chat?.partnerUsername ?: fallbackUsername },
            displayName = doc.displayName.ifBlank { chat?.partnerDisplayName ?: fallbackDisplayName.ifBlank { doc.username } },
            bio = doc.bio,
            category = doc.category,
            avatarUrl = doc.resolvedAvatarUrl(),
            bannerUrl = doc.bannerUrl,
            publicKey = doc.publicKey.ifBlank { chat?.partnerPublicKey.orEmpty() },
            connectionsCount = doc.connectionsCount.coerceAtLeast(
              if (connectionStatus == FriendConnectionStatus.FRIENDS) 1 else 0
            ),
            mipActive = doc.mipActive,
            mipPartnerName = doc.mipPartnerName,
            isPrivate = doc.isPrivate,
          ).let { UiState.Success(it) }
        } else {
          val resolvedName = chat?.partnerDisplayName?.ifBlank { null }
            ?: fallbackDisplayName.ifBlank { null }
            ?: fallbackUsername.ifBlank { null }
          val resolvedHandle = chat?.partnerUsername?.ifBlank { null }
            ?: fallbackUsername
          if (resolvedName != null || resolvedHandle.isNotBlank()) {
            UiState.Success(
              ResolvedPublicProfile(
                uid = targetUid,
                username = resolvedHandle,
                displayName = resolvedName ?: resolvedHandle,
                bio = "",
                avatarUrl = "",
                publicKey = chat?.partnerPublicKey.orEmpty(),
                connectionsCount = if (connectionStatus == FriendConnectionStatus.FRIENDS) 1 else 0,
                mipActive = chat?.isMipActive == true,
                mipPartnerName = if (chat?.isMipActive == true) myProfile.displayName else "",
                isPrivate = false,
              )
            )
          } else {

            UiState.Error(MioCopy.OTHER_PROFILE_UNAVAILABLE)
          }
        }
      }
    }

    val allowOnline = userSettings.activeNowEnabled && userSettings.showOnlineStatus
    val allowLastActive = userSettings.lastActiveEnabled
    val isVisibleOnline = allowOnline &&
      (presence?.isOnline == true) &&
      connectionStatus != FriendConnectionStatus.BLOCKED
    val visibleLastActiveMs = if (allowLastActive && connectionStatus != FriendConnectionStatus.BLOCKED) {
      presence?.lastActiveMs ?: 0L
    } else {
      0L
    }

    val isPrivateAccount = when (resolvedProfileState) {
      is UiState.Success -> resolvedProfileState.data.isPrivate
      else -> false
    }
    val isMomentsLocked = targetUid != myProfile.uid && isPrivateAccount && connectionStatus != FriendConnectionStatus.FRIENDS
    val resolvedMomentsState = if (isMomentsLocked) {
      UiState.Success(emptyList())
    } else {
      momState
    }

    OtherUserProfileUiState(
      profileState = resolvedProfileState,
      momentsState = resolvedMomentsState,
      connectionStatus = connectionStatus,
      chatId = pairChatId,
      isOnline = isVisibleOnline,
      lastActiveMs = visibleLastActiveMs,
      blockedByMe = chat?.blockedByMe == true,
      isFriendActionInFlight = inFlight,
      actionError = err,
      isPrivateAccount = isPrivateAccount,
      isMomentsLocked = isMomentsLocked,
      momentsLockedReason = if (isMomentsLocked) "This account is private — send or wait for an accepted friend request to see their moments" else null,
    )
  }.stateIn(

    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5000L),
    initialValue = OtherUserProfileUiState(),
  )

  fun retryProfile() {
    profileReloadTrigger.value++
    momentsReloadTrigger.value++
  }

  fun retryMoments() {
    momentsReloadTrigger.value++
  }

  fun clearActionError() {
    actionError.value = null
  }

  fun sendFriendRequest() {
    val profile = (uiState.value.profileState as? UiState.Success)?.data ?: return
    if (isActionInFlight.value || targetUid == myProfile.uid) return
    viewModelScope.launch {
      isActionInFlight.value = true
      actionError.value = null
      var targetClaim: UsernameClaim? = null
      if (profile.publicKey.isNotBlank()) {
        targetClaim = UsernameClaim(
          id = profile.username,
          uid = profile.uid,
          username = profile.username,
          displayName = profile.displayName,
          publicKey = profile.publicKey,
        )
      } else if (profile.username.isNotBlank()) {
        targetClaim = chatService.findUserByExactUsername(profile.username, myProfile.uid).getOrNull()
      }

      if (targetClaim == null) {
        actionError.value = "Unable to send friend request right now."
        isActionInFlight.value = false
        return@launch
      }

      chatService.sendChatRequest(myProfile, targetClaim)
        .onFailure { err ->
          actionError.value = toHumanMessage(err, "Unable to send friend request.")
        }
      isActionInFlight.value = false
    }
  }

  fun cancelFriendRequest() {
    if (pairChatId.isBlank() || isActionInFlight.value) return
    viewModelScope.launch {
      isActionInFlight.value = true
      actionError.value = null
      chatService.cancelOutgoingRequest(pairChatId)
        .onFailure { err ->
          actionError.value = toHumanMessage(err, "Could not cancel the friend request.")
        }
      isActionInFlight.value = false
    }
  }

  fun acceptFriendRequest() {
    if (pairChatId.isBlank() || isActionInFlight.value) return
    viewModelScope.launch {
      isActionInFlight.value = true
      actionError.value = null
      chatService.respondToChatRequest(pairChatId, accept = true)
        .onFailure { err ->
          actionError.value = toHumanMessage(err, "Could not accept the friend request.")
        }
      isActionInFlight.value = false
    }
  }

  fun removeFriend() {
    if (pairChatId.isBlank() || isActionInFlight.value) return
    viewModelScope.launch {
      isActionInFlight.value = true
      actionError.value = null
      chatService.removeFriendConnection(pairChatId)
        .onFailure { err ->
          actionError.value = toHumanMessage(err, "Could not update friend connection.")
        }
      isActionInFlight.value = false
    }
  }

  fun unblockUser() {
    if (pairChatId.isBlank() || isActionInFlight.value) return
    viewModelScope.launch {
      isActionInFlight.value = true
      actionError.value = null
      chatService.unblockUser(pairChatId, myProfile.uid, targetUid)
        .onFailure { err ->
          actionError.value = toHumanMessage(err, "Could not unblock user.")
        }
      isActionInFlight.value = false
    }
  }

  private fun deriveConnectionStatus(chat: ChatThreadPreview?, myUid: String): FriendConnectionStatus {
    if (chat == null) return FriendConnectionStatus.NONE
    if (chat.isBlockedAny) return FriendConnectionStatus.BLOCKED
    return when (chat.status) {
      ChatRequestStatus.ACCEPTED -> FriendConnectionStatus.FRIENDS
      ChatRequestStatus.PENDING -> {
        if (chat.initiatorUid == myUid) FriendConnectionStatus.REQUEST_SENT
        else FriendConnectionStatus.REQUEST_RECEIVED
      }
      ChatRequestStatus.DECLINED -> FriendConnectionStatus.NONE
    }
  }
}
