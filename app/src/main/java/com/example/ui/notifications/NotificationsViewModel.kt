package com.example.ui.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.config.MioCopy
import com.example.data.model.AppNotificationItem
import com.example.data.model.AppNotificationType
import com.example.data.model.UiState
import com.example.data.remote.NotificationsService
import com.example.data.remote.toHumanMessage
import com.example.data.remote.unwrapFirestoreError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationsViewModel(
  private val notificationsService: NotificationsService,
  private val currentUserId: String,
  private val currentDeviceId: String,
) : ViewModel() {

  private val reloadTrigger = MutableStateFlow(0)

  val notificationsState: StateFlow<UiState<List<AppNotificationItem>>> = reloadTrigger
    .flatMapLatest {
      notificationsService.observeNotifications(currentUserId)
        .map<List<AppNotificationItem>, UiState<List<AppNotificationItem>>> { items ->
          UiState.Success(items)
        }
        .catch { error ->
          val root = unwrapFirestoreError(error) ?: throw error
          emit(UiState.Error(toHumanMessage(root, MioCopy.NOTIFICATIONS_ERROR_LOAD)))
        }
    }
    .stateIn(
      scope = viewModelScope,
      started = SharingStarted.Eagerly,
      initialValue = UiState.Loading,
    )

  val unreadCount: StateFlow<Int> = notificationsState
    .map { state ->
      (state as? UiState.Success)?.data
        ?.count { it.isUnreadForBadge(currentDeviceId) }
        ?: 0
    }
    .stateIn(
      scope = viewModelScope,
      started = SharingStarted.Eagerly,
      initialValue = 0,
    )

  private val _actionMessage = MutableStateFlow<String?>(null)
  val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

  private val _actionError = MutableStateFlow<String?>(null)
  val actionError: StateFlow<String?> = _actionError.asStateFlow()

  private val _busyNotificationIds = MutableStateFlow<Set<String>>(emptySet())
  val busyNotificationIds: StateFlow<Set<String>> = _busyNotificationIds.asStateFlow()

  private val _sessionRevoked = MutableStateFlow(false)
  val sessionRevoked: StateFlow<Boolean> = _sessionRevoked.asStateFlow()

  private val _nowMs = MutableStateFlow(System.currentTimeMillis())
  val nowMs: StateFlow<Long> = _nowMs.asStateFlow()

  init {
    viewModelScope.launch {
      while (true) {
        delay(30_000L)
        _nowMs.value = System.currentTimeMillis()
      }
    }
    viewModelScope.launch {
      try {
        notificationsService.registerCurrentDeviceSession(currentUserId, currentDeviceId)
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        // Non-fatal startup registration failure; retry on next session
      }
    }
    viewModelScope.launch {
      notificationsService.observeCurrentSessionRevoked(currentUserId, currentDeviceId)
        .catch { /* Never crash root session if listener fails */ }
        .collect { revoked ->
          if (revoked) {
            _sessionRevoked.value = true
          }
        }
    }
  }

  fun retry() {
    _actionError.value = null
    reloadTrigger.value += 1
  }

  fun clearFeedback() {
    _actionMessage.value = null
    _actionError.value = null
  }

  fun markSocialAsRead() {
    val current = (notificationsState.value as? UiState.Success)?.data ?: return
    val unreadIds = current
      .filter {
        (it.type == AppNotificationType.STORY_LIKE || it.type == AppNotificationType.STORY_COMMENT) &&
          !it.read
      }
      .map { it.id }
    if (unreadIds.isEmpty()) return
    viewModelScope.launch {
      notificationsService.markSocialNotificationsRead(currentUserId, unreadIds)
    }
  }

  fun respondOkayToLoginAlert(item: AppNotificationItem, onDone: () -> Unit = {}) {
    if (item.id in _busyNotificationIds.value) return
    _actionError.value = null
    _actionMessage.value = null
    _busyNotificationIds.value = _busyNotificationIds.value + item.id
    viewModelScope.launch {
      try {
        val res = notificationsService.markLoginAlertOkay(currentUserId, item.id)
        res.onSuccess {
          _nowMs.value = System.currentTimeMillis()
          _actionMessage.value = MioCopy.NOTIFICATIONS_LOGIN_OKAY_SUCCESS
          onDone()
        }.onFailure { err ->
          _actionError.value = toHumanMessage(err, MioCopy.NOTIFICATIONS_LOGIN_OKAY_ERROR)
        }
      } finally {
        _busyNotificationIds.value = _busyNotificationIds.value - item.id
      }
    }
  }

  fun logoutOtherDevice(item: AppNotificationItem, onDone: () -> Unit = {}) {
    if (item.id in _busyNotificationIds.value) return
    if (item.targetDeviceId.isBlank() || item.targetDeviceId == currentDeviceId) return
    _actionError.value = null
    _actionMessage.value = null
    _busyNotificationIds.value = _busyNotificationIds.value + item.id
    viewModelScope.launch {
      try {
        val res = notificationsService.logoutOtherDeviceFromAlert(
          uid = currentUserId,
          notificationId = item.id,
          targetDeviceId = item.targetDeviceId,
          currentDeviceId = currentDeviceId,
        )
        res.onSuccess {
          _nowMs.value = System.currentTimeMillis()
          _actionMessage.value = MioCopy.NOTIFICATIONS_LOGIN_LOGOUT_SUCCESS
          onDone()
        }.onFailure { err ->
          _actionError.value = toHumanMessage(err, MioCopy.NOTIFICATIONS_LOGIN_LOGOUT_ERROR)
        }
      } finally {
        _busyNotificationIds.value = _busyNotificationIds.value - item.id
      }
    }
  }
}
