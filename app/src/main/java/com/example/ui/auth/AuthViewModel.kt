package com.example.ui.auth

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.core.config.FirebaseAppGuard
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.remote.AuthService
import com.example.data.remote.toHumanMessage
import com.example.data.remote.unwrapFirestoreError
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

fun attemptAutoSignIn(
  context: Context,
  credentialManager: CredentialManager?,
  onAuthSuccess: () -> Unit,
  onUnauthenticated: () -> Unit,
  scope: CoroutineScope,
) {
  val auth = FirebaseAppGuard.safeAuthOrNull(context)
  if (auth == null) {
    onUnauthenticated()
    return
  }
  if (auth.currentUser != null) {
    onAuthSuccess()
    return
  }
  if (credentialManager == null) {
    onUnauthenticated()
    return
  }
  val clientId = try {
    context.getString(R.string.default_web_client_id)
  } catch (_: Exception) {
    onUnauthenticated()
    return
  }
  val googleIdOption = GetGoogleIdOption.Builder()
    .setFilterByAuthorizedAccounts(true)
    .setServerClientId(clientId)
    .setAutoSelectEnabled(true)
    .build()
  val request = GetCredentialRequest.Builder()
    .addCredentialOption(googleIdOption)
    .build()

  scope.launch {
    try {
      val cred = credentialManager.getCredential(context, request).credential
      if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
        auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
        onAuthSuccess()
      } else {
        onUnauthenticated()
      }
    } catch (_: Exception) {
      onUnauthenticated()
    }
  }
}

fun onGoogleSignInClicked(
  context: Context,
  credentialManager: CredentialManager?,
  onAuthSuccess: () -> Unit,
  onAuthError: (String) -> Unit,
  scope: CoroutineScope,
  onAuthCancelled: () -> Unit = {},
) {
  val auth = FirebaseAppGuard.safeAuthOrNull(context)
  if (auth == null) {
    onAuthError("App services are still initializing. Please try again in a moment.")
    return
  }
  if (credentialManager == null) {
    onAuthError("Google Sign-In is not supported on this device/emulator.")
    return
  }
  val clientId = try {
    context.getString(R.string.default_web_client_id)
  } catch (_: Exception) {
    onAuthError("Google Sign-In configuration missing.")
    return
  }
  val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
  val request = GetCredentialRequest.Builder()
    .addCredentialOption(signInOption)
    .build()

  scope.launch {
    try {
      val activityContext = context as? Activity ?: context
      val cred = credentialManager.getCredential(activityContext, request).credential
      if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
        auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
        onAuthSuccess()
      } else {
        onAuthError("Unexpected sign-in credential type.")
      }
    } catch (e: GetCredentialCancellationException) {
      Log.w("Auth", "Google Sign-In cancelled: ${e.javaClass.simpleName}")
      onAuthCancelled()
    } catch (e: NoCredentialException) {
      Log.w("Auth", "No Google account available: ${e.javaClass.simpleName}")
      onAuthError("No Google account is signed in on this device yet.")
    } catch (e: Exception) {
      Log.w("Auth", "Google Sign-In failed: ${e.javaClass.simpleName}")
      onAuthError(toHumanMessage(e, "Sign in failed. Please check your connection and try again."))
    }
  }
}

fun performSignOut(
  credentialManager: CredentialManager?,
  scope: CoroutineScope,
  onClearLocalArtifacts: suspend () -> Unit = {},
  onSignOutComplete: () -> Unit = {},
) {
  scope.launch {
    withContext(NonCancellable) {
      try {
        onClearLocalArtifacts()
        credentialManager?.clearCredentialState(ClearCredentialStateRequest())
      } catch (e: Exception) {
        Log.w("Auth", "Failed to clear credential state: ${e.javaClass.simpleName}")
      } finally {
        runCatching { Firebase.auth.signOut() }
        onSignOutComplete()
      }
    }
  }
}

class ProfileViewModel(
  private val authService: AuthService,
  private val currentUserId: String,
  private val offlineCache: com.example.data.local.OfflineSnapshotCache? = null,
  private val isNetworkOnline: () -> Boolean = { true },
) : ViewModel() {

  @Volatile
  private var lastKnownProfile: UserProfile? = null

  private sealed interface ProfileFetchEvent {
    data class Loaded(val profile: UserProfile?) : ProfileFetchEvent
    data class Failed(val error: Throwable) : ProfileFetchEvent
    data object OfflineTimeout : ProfileFetchEvent
  }

  private val reloadTrigger = MutableStateFlow(0)

  @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
  val profileState: StateFlow<UiState<UserProfile?>> = reloadTrigger.flatMapLatest {
    kotlinx.coroutines.flow.flow {
      val cached = if (lastKnownProfile != null) {
        lastKnownProfile
      } else if (offlineCache != null) {
        withContext(kotlinx.coroutines.Dispatchers.IO) {
          offlineCache.loadUserProfile(currentUserId)
        }
      } else {
        null
      }
      if (cached != null) {
        lastKnownProfile = cached
        emit(UiState.Success(cached))
      }

      var receivedEmission = false
      val remoteFlow = authService.observeUserProfile(currentUserId)
        .map<UserProfile?, ProfileFetchEvent> { ProfileFetchEvent.Loaded(it) }
        .catch { error ->
          val root = unwrapFirestoreError(error) ?: throw error
          emit(ProfileFetchEvent.Failed(root))
        }
      val timeoutFlow = kotlinx.coroutines.flow.flow {
        if (lastKnownProfile == null && !isNetworkOnline()) {
          kotlinx.coroutines.delay(1500L)
          emit(ProfileFetchEvent.OfflineTimeout)
        }
      }

      kotlinx.coroutines.flow.merge(remoteFlow, timeoutFlow).collect { event ->
        when (event) {
          is ProfileFetchEvent.Loaded -> {
            receivedEmission = true
            val profile = event.profile
            if (profile != null) {
              lastKnownProfile = profile
              if (offlineCache != null) {
                withContext(kotlinx.coroutines.Dispatchers.IO) {
                  offlineCache.saveUserProfile(profile)
                }
              }
              viewModelScope.launch {
                try {
                  authService.syncPublicKeyIfNeeded(profile)
                } catch (e: CancellationException) {
                  throw e
                } catch (_: Exception) {
                  // Non-fatal background key sync
                }
              }
              emit(UiState.Success(profile))
            } else {
              val fallback = lastKnownProfile
              if (fallback != null && !isNetworkOnline()) {
                emit(UiState.Success(fallback))
              } else {
                emit(UiState.Success(null))
              }
            }
          }
          is ProfileFetchEvent.Failed -> {
            val fallback = lastKnownProfile
            if (fallback != null) {
              emit(UiState.Success(fallback))
            } else if (com.example.data.remote.isOfflineOrNetworkError(event.error)) {
              emit(UiState.Error("You're offline. Connect once to finish loading your profile."))
            } else {
              emit(UiState.Error(toHumanMessage(event.error, "Unable to load your profile.")))
            }
          }
          ProfileFetchEvent.OfflineTimeout -> {
            if (!receivedEmission && lastKnownProfile == null) {
              emit(UiState.Error("You're offline. Connect once to finish loading your profile."))
            }
          }
        }
      }
    }
  }
    .stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000L),
      initialValue = UiState.Loading,
    )

  private val _actionError = MutableStateFlow<String?>(null)
  val actionError: StateFlow<String?> = _actionError.asStateFlow()

  private val _isSubmitting = MutableStateFlow(false)
  val isSubmitting: StateFlow<Boolean> = _isSubmitting.asStateFlow()

  fun retryProfileLoad() {
    reloadTrigger.value += 1
  }

  fun clearError() {
    _actionError.value = null
  }

  fun claimUsernameAndCreateProfile(
    username: String,
    displayName: String,
    ageConfirmed: Boolean,
  ) {
    viewModelScope.launch {
      _isSubmitting.value = true
      _actionError.value = null
      val result = authService.claimUsernameAndCreateProfile(
        uid = currentUserId,
        rawUsername = username,
        displayName = displayName,
        ageConfirmed = ageConfirmed,
      )
      result.onFailure { err ->
        _actionError.value = toHumanMessage(err, "Could not claim username. Please try again.")
      }
      _isSubmitting.value = false
    }
  }

  fun updateDisplayName(username: String, displayName: String, onSuccess: () -> Unit = {}) {
    viewModelScope.launch {
      _isSubmitting.value = true
      _actionError.value = null
      val result = authService.updateDisplayName(currentUserId, username, displayName)
      result.onSuccess { onSuccess() }
        .onFailure { err -> _actionError.value = toHumanMessage(err, "Could not update name.") }
      _isSubmitting.value = false
    }
  }

  fun updateProfile(
    displayName: String,
    bio: String,
    photoUrl: String,
    onSuccess: () -> Unit = {},
  ) {
    viewModelScope.launch {
      _isSubmitting.value = true
      _actionError.value = null
      val result = authService.updateProfile(currentUserId, displayName, bio, photoUrl)
      result.onSuccess { onSuccess() }
        .onFailure { err -> _actionError.value = toHumanMessage(err, "Could not update profile.") }
      _isSubmitting.value = false
    }
  }

  fun updateCategory(
    category: String,
    onSuccess: () -> Unit = {},
  ) {
    viewModelScope.launch {
      _isSubmitting.value = true
      _actionError.value = null
      val result = authService.updateCategory(currentUserId, category)
      result.onSuccess { onSuccess() }
        .onFailure { err ->
          _actionError.value = toHumanMessage(err, com.example.core.config.MioCopy.CATEGORY_SAVE_ERROR)
        }
      _isSubmitting.value = false
    }
  }

  fun updatePrivacy(isPrivate: Boolean, onSuccess: () -> Unit = {}) {
    viewModelScope.launch {
      _isSubmitting.value = true
      _actionError.value = null
      val result = authService.updatePrivacy(currentUserId, isPrivate)
      result.onSuccess { onSuccess() }
        .onFailure { err -> _actionError.value = toHumanMessage(err, "Could not update privacy setting.") }
      _isSubmitting.value = false
    }
  }

  fun checkUsernameAvailability(username: String, onResult: (Boolean) -> Unit) {
    viewModelScope.launch {
      val result = authService.checkUsernameAvailable(username)
      onResult(result.getOrDefault(false))
    }
  }

  fun changeUsername(
    oldUsername: String,
    newUsername: String,
    onSuccess: () -> Unit = {},
  ) {
    viewModelScope.launch {
      _isSubmitting.value = true
      _actionError.value = null
      val result = authService.changeUsername(currentUserId, oldUsername, newUsername)
      result.onSuccess { onSuccess() }
        .onFailure { err -> _actionError.value = toHumanMessage(err, "Could not change username.") }
      _isSubmitting.value = false
    }
  }

  fun syncFcmToken(token: String) {
    val clean = token.trim()
    if (clean.isBlank()) return
    viewModelScope.launch {
      authService.syncFcmToken(currentUserId, clean)
    }
  }

  fun updateNotificationPreferences(notificationsEnabled: Boolean, callNotificationsEnabled: Boolean) {
    viewModelScope.launch {
      authService.updateNotificationPreferences(
        uid = currentUserId,
        notificationsEnabled = notificationsEnabled,
        callNotificationsEnabled = callNotificationsEnabled,
      )
    }
  }

  fun updateSaveToGalleryDefault(enabled: Boolean) {
    viewModelScope.launch {
      authService.updateSaveToGalleryDefault(currentUserId, enabled)
    }
  }

  fun updatePresenceAndReceiptSettings(
    activeNowEnabled: Boolean,
    lastActiveEnabled: Boolean,
    readReceiptsEnabled: Boolean,
  ) {
    viewModelScope.launch {
      authService.updatePresenceAndReceiptSettings(
        uid = currentUserId,
        activeNowEnabled = activeNowEnabled,
        lastActiveEnabled = lastActiveEnabled,
        readReceiptsEnabled = readReceiptsEnabled,
      )
    }
  }

  fun deleteAccount(username: String, onSuccess: () -> Unit) {
    viewModelScope.launch {
      _isSubmitting.value = true
      _actionError.value = null
      val result = authService.deleteAccount(currentUserId, username)
      result.onSuccess { onSuccess() }
        .onFailure { err ->
          _actionError.value = toHumanMessage(err, "Could not delete account right now.")
        }
      _isSubmitting.value = false
    }
  }
}
