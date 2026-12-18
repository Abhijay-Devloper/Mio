package com.example

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.core.calls.CallSessionHolder
import com.example.core.calls.MioCallForegroundService
import com.example.core.calls.WebRtcCallManager
import com.example.core.config.FirebaseAppGuard
import com.example.core.config.MioConstants
import com.example.core.config.MioCopy
import com.example.core.crypto.CryptoService
import com.example.core.crypto.EcdhAesCryptoService
import com.example.core.feedback.MoodFeedbackManager
import com.example.core.notifications.ActiveChatTracker
import com.example.core.notifications.MioNotificationHelper
import com.example.data.local.LocalMomentEntity
import com.example.data.local.MioDatabase
import com.example.data.local.MioPreferences
import com.example.data.local.MioUserSettings
import com.example.data.local.OfflineSnapshotCache
import com.example.data.model.CallErrorNotice
import com.example.data.model.CallStatus
import com.example.data.model.CallType
import com.example.data.model.ChatRequestStatus
import com.example.data.model.ChatThreadPreview
import com.example.data.model.IncomingCallInvite
import com.example.data.model.MomentItem
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.remote.FirebaseAuthRepository
import com.example.data.remote.FirebaseChatRepository
import com.example.data.remote.FirebaseMipRepository
import com.example.data.remote.FirebaseMomentsRepository
import com.example.data.remote.FirebaseNotificationsRepository
import com.example.data.remote.FirebasePublicProfileRepository
import com.example.data.remote.FirebaseStoriesRepository
import com.example.data.remote.PresenceService
import com.example.data.remote.RtdbPresenceRepository
import com.example.data.remote.StoryCleanupHelper
import com.example.data.remote.toHumanMessage
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.OnboardingScreen
import com.example.ui.auth.ProfileViewModel
import com.example.ui.auth.attemptAutoSignIn
import com.example.ui.auth.performSignOut
import com.example.ui.calls.ActiveCallScreen
import com.example.ui.calls.IncomingCallOverlay
import com.example.ui.calls.MinimizedCallBanner
import com.example.ui.chats.ChatDetailScreen
import com.example.ui.chats.ChatDetailViewModel
import com.example.ui.chats.ChatListScreen
import com.example.ui.chats.ChatListViewModel
import com.example.ui.chats.SearchScreen
import com.example.ui.chats.StoryViewerDialog
import com.example.ui.calls.CallsScreen
import com.example.ui.components.LocalMomentOverlayController
import com.example.ui.components.MioDiscreteBottomBar
import com.example.ui.components.MioDiscreteTab
import com.example.ui.components.MioErrorState
import com.example.ui.components.MioLoadingState
import com.example.ui.components.MomentExpansionOverlay
import com.example.ui.components.MomentOverlayController
import com.example.ui.components.OpeningIntroVideo
import com.example.ui.notifications.NotificationsScreen
import com.example.ui.notifications.NotificationsViewModel
import com.example.ui.profile.OtherUserProfileScreen
import com.example.ui.profile.OtherUserProfileViewModel
import com.example.ui.settings.CategoryPickerScreen
import com.example.ui.settings.EditProfileScreen
import com.example.ui.settings.LegalDocumentType
import com.example.ui.settings.LegalScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.theme.MioColors
import com.example.ui.theme.MioMotion
import com.example.ui.theme.MioTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt

private fun isNetworkCurrentlyAvailable(cm: ConnectivityManager?): Boolean {
  if (cm == null) return true
  return runCatching {
    val activeNetwork = cm.activeNetwork ?: return@runCatching false
    val caps = cm.getNetworkCapabilities(activeNetwork) ?: return@runCatching false
    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
  }.getOrDefault(true)
}

@Composable
fun rememberNetworkConnectivityState(): androidx.compose.runtime.State<Boolean> {
  val context = LocalContext.current
  val cm = remember(context) {
    context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
  }
  val isConnected = remember(cm) { mutableStateOf(isNetworkCurrentlyAvailable(cm)) }
  DisposableEffect(cm) {
    val refresh = {
      isConnected.value = isNetworkCurrentlyAvailable(cm)
    }
    refresh()
    val callback = object : ConnectivityManager.NetworkCallback() {
      override fun onAvailable(network: Network) {
        isConnected.value = true
      }

      override fun onLost(network: Network) {
        refresh()
      }

      override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
        isConnected.value = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ||
          isNetworkCurrentlyAvailable(cm)
      }

      override fun onUnavailable() {
        refresh()
      }
    }
    runCatching { cm?.registerDefaultNetworkCallback(callback) }
    onDispose {
      runCatching { cm?.unregisterNetworkCallback(callback) }
    }
  }
  return isConnected
}

object MioRoutes {
  const val ROUTE_MAIN_TABS = "main_tabs"
  const val ROUTE_CHATS = "chats"
  const val ROUTE_SEARCH = "search"
  const val ROUTE_CALLS = "calls"
  const val ROUTE_SETTINGS = "settings"
  const val ROUTE_CHAT_DETAIL = "chat_detail/{chatId}?fromCircle={fromCircle}"
  const val ROUTE_OTHER_PROFILE = "other_profile/{targetUid}?username={username}&displayName={displayName}"
  const val ROUTE_PRIVACY = "privacy"
  const val ROUTE_TERMS = "terms"
  const val ROUTE_EDIT_PROFILE = "edit_profile"
  const val ROUTE_CATEGORY_PICKER = "category_picker"
  const val ROUTE_NOTIFICATIONS = "notifications"

  fun chatDetail(chatId: String, fromCircle: Boolean = false): String =
    "chat_detail/$chatId?fromCircle=$fromCircle"

  fun otherProfile(
    uid: String,
    username: String = "",
    displayName: String = "",
  ): String =
    "other_profile/${Uri.encode(uid)}?username=${Uri.encode(username)}&displayName=${Uri.encode(displayName)}"
}


private data class PendingIncomingCallAction(
  val invite: IncomingCallInvite,
  val autoAnswer: Boolean,
)

class MainActivity : ComponentActivity() {
  private val pendingChatIdState = MutableStateFlow<String?>(null)
  private val pendingOpenActiveCallState = MutableStateFlow(false)
  private val pendingIncomingCallActionState = MutableStateFlow<PendingIncomingCallAction?>(null)
  private var callWakeLock: PowerManager.WakeLock? = null

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      splashScreen.setOnExitAnimationListener { splashScreenView ->
        splashScreenView.remove()
      }
    }
    enableEdgeToEdge()
    processIntent(intent)
    setContent {
      val pendingChatId by pendingChatIdState.collectAsStateWithLifecycle()
      val pendingOpenActiveCall by pendingOpenActiveCallState.collectAsStateWithLifecycle()
      val pendingIncomingCallAction by pendingIncomingCallActionState.collectAsStateWithLifecycle()
      MioTheme {
        MioRootApp(
          pendingChatId = pendingChatId,
          pendingOpenActiveCall = pendingOpenActiveCall,
          pendingIncomingCallAction = pendingIncomingCallAction,
          onConsumePendingChatId = { pendingChatIdState.value = null },
          onConsumePendingOpenActiveCall = { pendingOpenActiveCallState.value = false },
          onConsumePendingIncomingCallAction = { pendingIncomingCallActionState.value = null },
          onCallWakeStateChanged = { holdCpuWakeLock, keepScreenOn, showOverLockScreen, turnScreenOn ->
            updateCallWakeState(holdCpuWakeLock, keepScreenOn, showOverLockScreen, turnScreenOn)
          },
        )
      }
    }
  }

  override fun onDestroy() {
    updateCallWakeState(
      holdCpuWakeLock = false,
      keepScreenOn = false,
      showOverLockScreen = false,
      turnScreenOn = false,
    )
    super.onDestroy()
  }

  private fun updateCallWakeState(
    holdCpuWakeLock: Boolean,
    keepScreenOn: Boolean,
    showOverLockScreen: Boolean,
    turnScreenOn: Boolean,
  ) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
      setShowWhenLocked(showOverLockScreen)
      setTurnScreenOn(turnScreenOn)
    } else {
      @Suppress("DEPRECATION")
      if (showOverLockScreen) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
      } else {
        window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
      }
      @Suppress("DEPRECATION")
      if (turnScreenOn) {
        window.addFlags(WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
      } else {
        window.clearFlags(WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
      }
    }

    if (keepScreenOn) {
      window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    } else {
      window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    if (holdCpuWakeLock) {
      runCatching {
        if (callWakeLock?.isHeld != true) {
          val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
          callWakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, CALL_WAKELOCK_TAG)?.apply {
            setReferenceCounted(false)
            acquire(CALL_WAKELOCK_TIMEOUT_MS)
          }
        }
      }
    } else {
      runCatching {
        if (callWakeLock?.isHeld == true) {
          callWakeLock?.release()
        }
      }
      callWakeLock = null
    }
  }

  private companion object {
    const val CALL_WAKELOCK_TAG = "Mio:CallingActivityWakeLock"
    const val CALL_WAKELOCK_TIMEOUT_MS = 12 * 60 * 60 * 1000L
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    processIntent(intent)
  }

  private fun processIntent(intent: Intent?) {
    if (intent == null) return
    when (intent.action) {
      MioCallForegroundService.ACTION_OPEN_ACTIVE_CALL -> {
        pendingOpenActiveCallState.value = true
        return
      }
      MioNotificationHelper.ACTION_ANSWER_INCOMING_CALL -> {
        MioNotificationHelper.parseIncomingCallInvite(intent)?.let { invite ->
          pendingIncomingCallActionState.value = PendingIncomingCallAction(invite, autoAnswer = true)
          return
        }
      }
      MioNotificationHelper.ACTION_VIEW_INCOMING_CALL -> {
        MioNotificationHelper.parseIncomingCallInvite(intent)?.let { invite ->
          pendingIncomingCallActionState.value = PendingIncomingCallAction(invite, autoAnswer = false)
          return
        }
      }
    }

    val nextChatId = extractSafeChatId(intent)
    if (nextChatId != null) {
      pendingChatIdState.value = nextChatId
    }
  }

  private fun extractSafeChatId(intent: Intent?): String? {
    val rawChatId = intent?.getStringExtra(MioNotificationHelper.EXTRA_OPEN_CHAT_ID)
      ?: intent?.getStringExtra("chatId")
    return rawChatId?.takeIf { MioConstants.SAFE_ID_REGEX.matches(it) }
  }
}

@Composable
private fun MioRootApp(
  pendingChatId: String?,
  pendingOpenActiveCall: Boolean,
  pendingIncomingCallAction: PendingIncomingCallAction?,
  onConsumePendingChatId: () -> Unit,
  onConsumePendingOpenActiveCall: () -> Unit,
  onConsumePendingIncomingCallAction: () -> Unit,
  onCallWakeStateChanged: (
    holdCpuWakeLock: Boolean,
    keepScreenOn: Boolean,
    showOverLockScreen: Boolean,
    turnScreenOn: Boolean,
  ) -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val credentialManager = remember(context) {
    runCatching { CredentialManager.create(context) }.getOrNull()
  }

  var firebaseInitAttempt by remember { mutableIntStateOf(0) }
  val firebaseReady = remember(firebaseInitAttempt) {
    FirebaseAppGuard.ensureInitialized(context)
  }
  val firebaseAuth = remember(firebaseInitAttempt, firebaseReady) {
    if (firebaseReady) FirebaseAppGuard.safeAuthOrNull(context) else null
  }

  val hasCallContext = CallSessionHolder.activeManager?.activeCall?.value != null ||
    pendingOpenActiveCall ||
    pendingIncomingCallAction != null
  var showIntro by rememberSaveable { mutableStateOf(!hasCallContext) }
  LaunchedEffect(hasCallContext) {
    if (hasCallContext) {
      showIntro = false
    }
  }
  var currentUser by remember(firebaseAuth) { mutableStateOf(firebaseAuth?.currentUser) }
  var unauthLegalPage by rememberSaveable { mutableStateOf<LegalDocumentType?>(null) }

  DisposableEffect(firebaseAuth) {
    if (firebaseAuth == null) {
      onDispose {}
    } else {
      val listener = FirebaseAuth.AuthStateListener { auth ->
        currentUser = auth.currentUser
      }
      firebaseAuth.addAuthStateListener(listener)
      onDispose { firebaseAuth.removeAuthStateListener(listener) }
    }
  }

  LaunchedEffect(firebaseAuth) {
    if (firebaseAuth == null) return@LaunchedEffect
    val keepSignedIn = runCatching {
      MioPreferences(context.applicationContext).settings.first().keepSignedIn
    }.getOrDefault(true)
    if (!keepSignedIn) {
      runCatching { firebaseAuth.signOut() }
      currentUser = null
    } else {
      attemptAutoSignIn(
        context = context,
        credentialManager = credentialManager,
        onAuthSuccess = { currentUser = firebaseAuth.currentUser },
        onUnauthenticated = {},
        scope = scope,
      )
    }
  }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(if (showIntro) MioColors.PureBlack else MioColors.PlumBase),
  ) {
    Surface(
      color = MioColors.PlumBase,
      modifier = Modifier.fillMaxSize(),
    ) {
      if (firebaseAuth == null) {
        MioErrorState(
          message = "Mio could not finish starting up right now. Please try again.",
          onRetry = { firebaseInitAttempt++ },
        )
      } else {
      val user = currentUser
      if (user == null) {
        val legal = unauthLegalPage
        if (legal != null) {
          BackHandler { unauthLegalPage = null }
          LegalScreen(type = legal, onBack = { unauthLegalPage = null })
        } else {
          AuthScreen(
            onAuthSuccess = { currentUser = firebaseAuth.currentUser },
            onOpenPrivacy = { unauthLegalPage = LegalDocumentType.PRIVACY },
            onOpenTerms = { unauthLegalPage = LegalDocumentType.TERMS },
          )
        }
      } else {
        val uid = user.uid
        key(uid) {
          AuthenticatedMioSession(
            currentUserId = uid,
            defaultDisplayName = user.displayName ?: "",
            pendingChatId = pendingChatId,
            pendingOpenActiveCall = pendingOpenActiveCall,
            pendingIncomingCallAction = pendingIncomingCallAction,
            onConsumePendingChatId = onConsumePendingChatId,
            onConsumePendingOpenActiveCall = onConsumePendingOpenActiveCall,
            onConsumePendingIncomingCallAction = onConsumePendingIncomingCallAction,
            onCallWakeStateChanged = onCallWakeStateChanged,
            onSignOut = { clearRemoteToken ->
              performSignOut(
                credentialManager = credentialManager,
                scope = scope,
                onClearLocalArtifacts = {
                  clearRemoteToken()
                  CallSessionHolder.disposeSession(uid)
                  withContext(Dispatchers.IO) {
                    OfflineSnapshotCache(context.applicationContext).clearUser(uid)
                  }
                },
              ) {
                currentUser = null
              }
            },
          )
        }
      }
      }
    }

    AnimatedVisibility(
      visible = showIntro,
      enter = EnterTransition.None,
      exit = fadeOut(animationSpec = tween(durationMillis = MioConstants.INTRO_FADE_OUT_MS)),
      modifier = Modifier.fillMaxSize(),
    ) {
      OpeningIntroVideo(
        onFinished = { showIntro = false },
      )
    }
  }
}

@Composable
private fun AuthenticatedMioSession(
  currentUserId: String,
  defaultDisplayName: String,
  pendingChatId: String?,
  pendingOpenActiveCall: Boolean,
  pendingIncomingCallAction: PendingIncomingCallAction?,
  onConsumePendingChatId: () -> Unit,
  onConsumePendingOpenActiveCall: () -> Unit,
  onConsumePendingIncomingCallAction: () -> Unit,
  onCallWakeStateChanged: (
    holdCpuWakeLock: Boolean,
    keepScreenOn: Boolean,
    showOverLockScreen: Boolean,
    turnScreenOn: Boolean,
  ) -> Unit,
  onSignOut: (clearRemoteToken: suspend () -> Unit) -> Unit,
) {
  val context = LocalContext.current
  var reloadTick by remember { mutableIntStateOf(0) }
  var onboardingLegalPage by rememberSaveable { mutableStateOf<LegalDocumentType?>(null) }
  val isConnectedState = rememberNetworkConnectivityState()
  val offlineCache = remember(context) { OfflineSnapshotCache(context.applicationContext) }
  val presenceService: PresenceService = remember(currentUserId) {
    val appCtx = context.applicationContext
    RtdbPresenceRepository(
      firestoreProvider = { com.example.core.config.FirebaseAppGuard.safeFirestoreOrNull(appCtx) },
    )
  }
  val callManager = remember(currentUserId) {
    CallSessionHolder.getOrCreate(context.applicationContext, currentUserId)
  }

  val profileViewModel: ProfileViewModel = viewModel(
    key = "${currentUserId}_profile_$reloadTick",
    factory = viewModelFactory {
      initializer {
        val app = checkNotNull(this[APPLICATION_KEY])
        val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
        val crypto = EcdhAesCryptoService(app)
        val dao = MioDatabase.getInstance(app).localMessageDao()
        ProfileViewModel(
          authService = FirebaseAuthRepository(
            db = db,
            cryptoService = crypto,
            localMessageDao = dao,
            presenceService = presenceService,
            storyCleanupHelper = StoryCleanupHelper(db),
          ),
          currentUserId = currentUserId,
          offlineCache = offlineCache,
          isNetworkOnline = { isConnectedState.value },
        )
      }
    },
  )

  var wasOffline by remember(currentUserId) { mutableStateOf(!isConnectedState.value) }
  LaunchedEffect(isConnectedState.value) {
    if (!isConnectedState.value) {
      wasOffline = true
    } else if (wasOffline) {
      wasOffline = false
      profileViewModel.retryProfileLoad()
    }
  }

  val profileState by profileViewModel.profileState.collectAsStateWithLifecycle()
  val isSubmitting by profileViewModel.isSubmitting.collectAsStateWithLifecycle()
  val actionError by profileViewModel.actionError.collectAsStateWithLifecycle()

  when (val state = profileState) {
    is UiState.Loading -> MioLoadingState("Signing into Mio...")
    is UiState.Error -> MioErrorState(
      message = state.message,
      onRetry = {
        profileViewModel.retryProfileLoad()
        reloadTick++
      },
    )
    is UiState.Success -> {
      val profile = state.data
      if (profile == null) {
        val legal = onboardingLegalPage
        if (legal != null) {
          BackHandler { onboardingLegalPage = null }
          LegalScreen(type = legal, onBack = { onboardingLegalPage = null })
        } else {
          OnboardingScreen(
            defaultDisplayName = defaultDisplayName,
            isSubmitting = isSubmitting,
            errorMessage = actionError,
            onSubmit = { username, displayName, ageConfirmed ->
              profileViewModel.claimUsernameAndCreateProfile(username, displayName, ageConfirmed)
            },
            onOpenPrivacy = { onboardingLegalPage = LegalDocumentType.PRIVACY },
            onOpenTerms = { onboardingLegalPage = LegalDocumentType.TERMS },
            onSignOut = { onSignOut {} },
          )
        }
      } else {
        MioMainScaffold(
          myProfile = profile,
          currentUserId = currentUserId,
          profileViewModel = profileViewModel,
          presenceService = presenceService,
          callManager = callManager,
          offlineCache = offlineCache,
          isConnectedState = isConnectedState,
          pendingChatId = pendingChatId,
          pendingOpenActiveCall = pendingOpenActiveCall,
          pendingIncomingCallAction = pendingIncomingCallAction,
          onConsumePendingChatId = onConsumePendingChatId,
          onConsumePendingOpenActiveCall = onConsumePendingOpenActiveCall,
          onConsumePendingIncomingCallAction = onConsumePendingIncomingCallAction,
          onCallWakeStateChanged = onCallWakeStateChanged,
          onSignOut = {
            onSignOut {
              callManager.endCall(CallStatus.ENDED)
              val prefs = MioPreferences(context.applicationContext)
              val deviceId = runCatching { prefs.getOrCreateDeviceId() }.getOrNull().orEmpty()
              if (deviceId.isNotBlank()) {
                val db = FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))
                runCatching {
                  FirebaseNotificationsRepository(db).removeSession(currentUserId, deviceId)
                }
              }
              val hidePresence = runCatching {
                !prefs.settings.first().showOnlineStatus
              }.getOrDefault(false)
              presenceService.goOfflineAndClear(currentUserId, removeNode = hidePresence)
            }
          },
        )
      }
    }
  }
}

@Composable
private fun MioMainScaffold(
  myProfile: UserProfile,
  currentUserId: String,
  profileViewModel: ProfileViewModel,
  presenceService: PresenceService,
  callManager: WebRtcCallManager,
  offlineCache: OfflineSnapshotCache,
  isConnectedState: androidx.compose.runtime.State<Boolean>,
  pendingChatId: String?,
  pendingOpenActiveCall: Boolean,
  pendingIncomingCallAction: PendingIncomingCallAction?,
  onConsumePendingChatId: () -> Unit,
  onConsumePendingOpenActiveCall: () -> Unit,
  onConsumePendingIncomingCallAction: () -> Unit,
  onCallWakeStateChanged: (
    holdCpuWakeLock: Boolean,
    keepScreenOn: Boolean,
    showOverLockScreen: Boolean,
    turnScreenOn: Boolean,
  ) -> Unit,
  onSignOut: () -> Unit,
) {
  val context = LocalContext.current
  val focusManager = LocalFocusManager.current
  val scope = rememberCoroutineScope()
  val navController = rememberNavController()
  val navBackStackEntry by navController.currentBackStackEntryAsState()
  val currentRoute = navBackStackEntry?.destination?.route
  val pagerTabs = MioDiscreteTab.entries
  val pagerState = rememberPagerState(initialPage = 0, pageCount = { pagerTabs.size })
  val tabPagerChannel = remember { Channel<Pair<Boolean, Float>>(Channel.CONFLATED) }

  LaunchedEffect(pagerState) {
    var settleJob: Job? = null
    for ((isSettle, value) in tabPagerChannel) {
      settleJob?.cancel()
      if (isSettle) {
        val targetPage = value.roundToInt().coerceIn(0, pagerTabs.lastIndex)
        settleJob = launch {
          pagerState.animateScrollToPage(
            page = targetPage,
            animationSpec = tween(
              durationMillis = MioMotion.standardMs,
              easing = FastOutSlowInEasing,
            ),
          )
        }
      } else {
        val clamped = value.coerceIn(0f, (pagerTabs.size - 1).toFloat())
        val basePage = clamped.roundToInt().coerceIn(0, pagerTabs.lastIndex)
        val offset = (clamped - basePage).coerceIn(-0.5f, 0.5f)
        pagerState.scrollToPage(page = basePage, pageOffsetFraction = offset)
      }
    }
  }

  LaunchedEffect(pagerState.currentPage) {
    focusManager.clearFocus()
  }

  var chatListReloadTick by remember { mutableIntStateOf(0) }
  var mipActionError by rememberSaveable { mutableStateOf<String?>(null) }

  val preferences = remember(context) { MioPreferences(context.applicationContext) }
  val settings by preferences.settings.collectAsStateWithLifecycle(initialValue = MioUserSettings())
  val moodFeedbackManager = remember(context) { MoodFeedbackManager(context.applicationContext) }
  DisposableEffect(moodFeedbackManager) {
    onDispose {
      moodFeedbackManager.release()
    }
  }
  val cryptoService: CryptoService = remember(context) { EcdhAesCryptoService(context.applicationContext) }
  val keyFingerprint by produceState(initialValue = "Loading...", key1 = currentUserId) {
    value = runCatching { cryptoService.getKeyFingerprint(currentUserId) }
      .getOrDefault("Pending key setup")
  }

  val localMomentDao = remember(context) {
    MioDatabase.getInstance(context.applicationContext).localMomentDao()
  }
  val localCallLogDao = remember(context) {
    MioDatabase.getInstance(context.applicationContext).localCallLogDao()
  }
  val chatRepo = remember(currentUserId) {
    val db = FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))
    val dao = MioDatabase.getInstance(context).localMessageDao()
    FirebaseChatRepository(
      db,
      cryptoService,
      dao,
      settingsStore = preferences,
      filesDir = context.applicationContext.filesDir,
    )
  }
  val publicProfileRepo = remember(currentUserId) {
    val db = FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))
    FirebasePublicProfileRepository(db)
  }
  val momentsRepo = remember(currentUserId) {
    val db = FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))
    FirebaseMomentsRepository(db)
  }
  val notificationsRepo = remember(currentUserId) {
    val db = FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))
    FirebaseNotificationsRepository(db)
  }
  val currentDeviceIdState by produceState<String?>(initialValue = null, key1 = currentUserId) {
    value = runCatching { preferences.getOrCreateDeviceId() }.getOrNull()
  }
  val resolvedDeviceId = currentDeviceIdState.orEmpty()
  val notificationsViewModel: NotificationsViewModel? = currentDeviceIdState?.let { deviceId ->
    viewModel(
      key = "${currentUserId}_notifications_$deviceId",
      factory = viewModelFactory {
        initializer {
          NotificationsViewModel(
            notificationsService = notificationsRepo,
            currentUserId = currentUserId,
            currentDeviceId = deviceId,
          )
        }
      },
    )
  }
  val notificationsState = notificationsViewModel?.notificationsState?.collectAsStateWithLifecycle()?.value
    ?: UiState.Loading
  val unreadNotificationCount = notificationsViewModel?.unreadCount?.collectAsStateWithLifecycle()?.value ?: 0
  val notifActionMessage = notificationsViewModel?.actionMessage?.collectAsStateWithLifecycle()?.value
  val notifActionError = notificationsViewModel?.actionError?.collectAsStateWithLifecycle()?.value
  val busyNotificationIds = notificationsViewModel?.busyNotificationIds?.collectAsStateWithLifecycle()?.value
    ?: emptySet()
  val notifNowMs = notificationsViewModel?.nowMs?.collectAsStateWithLifecycle()?.value
    ?: System.currentTimeMillis()
  val sessionRevoked = notificationsViewModel?.sessionRevoked?.collectAsStateWithLifecycle()?.value ?: false
  var handledSessionRevocation by remember(currentUserId) { mutableStateOf(false) }
  LaunchedEffect(sessionRevoked) {
    if (sessionRevoked && !handledSessionRevocation) {
      handledSessionRevocation = true
      Toast.makeText(
        context,
        MioCopy.NOTIFICATIONS_SESSION_REVOKED_NOTICE,
        Toast.LENGTH_LONG,
      ).show()
      onSignOut()
    }
  }
  val blockedUsers by remember(chatRepo, currentUserId) {
    chatRepo.observeBlockedUsers(currentUserId)
      .catch { emit(emptyList()) }
  }.collectAsStateWithLifecycle(initialValue = emptyList())
  val localMoments by localMomentDao.observeMoments(currentUserId).collectAsStateWithLifecycle(initialValue = emptyList())
  val callLogs by localCallLogDao.observeCallLogs(currentUserId).collectAsStateWithLifecycle(initialValue = emptyList())
  val cloudOwnMoments by remember(momentsRepo, currentUserId) {
    momentsRepo.observeUserMoments(currentUserId, isOwner = true)
      .catch { emit(emptyList()) }
  }.collectAsStateWithLifecycle(initialValue = emptyList())
  val ownMoments = remember(cloudOwnMoments, localMoments, myProfile) {
    val localById = localMoments.associateBy { it.id }
    val mergedFromCloud = cloudOwnMoments.map { cloud ->
      val localMatch = localById[cloud.id]
      if (localMatch != null && localMatch.imagePath.isNotBlank()) {
        cloud.copy(localImagePath = localMatch.imagePath)
      } else {
        cloud
      }
    }
    val cloudIds = cloudOwnMoments.map { it.id }.toSet()
    val localOnly = localMoments
      .filter { it.id !in cloudIds }
      .map { local ->
        MomentItem(
          id = local.id,
          authorUid = local.ownerUid,
          authorUsername = myProfile.username,
          authorDisplayName = myProfile.displayName,
          authorAvatarUrl = myProfile.resolvedAvatarUrl(),
          authorPhotoUrl = myProfile.resolvedAvatarUrl(),
          localImagePath = local.imagePath,
          caption = local.caption,
          createdAtMs = local.createdAtMs,
        )
      }
    (mergedFromCloud + localOnly).sortedByDescending { it.createdAtMs }
  }

  val chatListViewModel: ChatListViewModel = viewModel(
    key = "${currentUserId}_chatlist_$chatListReloadTick",
    factory = viewModelFactory {
      initializer {
        val app = checkNotNull(this[APPLICATION_KEY])
        val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
        val crypto = EcdhAesCryptoService(app)
        val dao = MioDatabase.getInstance(app).localMessageDao()
        val prefs = MioPreferences(app)
        ChatListViewModel(
          chatService = FirebaseChatRepository(
            db,
            crypto,
            dao,
            settingsStore = prefs,
            filesDir = app.filesDir,
          ),
          presenceService = presenceService,
          preferences = prefs,
          currentUserId = currentUserId,
          storiesService = FirebaseStoriesRepository(db, StoryCleanupHelper(db)),
          moodFeedbackManager = moodFeedbackManager,
          offlineCache = offlineCache,
          isNetworkOnline = { isConnectedState.value },
          notificationsService = notificationsRepo,
        )
      }
    },
  )

  val chatsState by chatListViewModel.chatsState.collectAsStateWithLifecycle()
  val chatMetaMap by chatListViewModel.chatMetaMap.collectAsStateWithLifecycle()
  val storyGroups by chatListViewModel.storyGroups.collectAsStateWithLifecycle()
  val storyViews by chatListViewModel.storyViews.collectAsStateWithLifecycle()
  val storyViewRecords by chatListViewModel.storyViewRecords.collectAsStateWithLifecycle()
  val storyViewerProfiles by chatListViewModel.storyViewerProfiles.collectAsStateWithLifecycle()
  val storyUploadStage by chatListViewModel.storyUploadStage.collectAsStateWithLifecycle()
  val storyUploadError by chatListViewModel.storyUploadError.collectAsStateWithLifecycle()
  val storyViewerNotice by chatListViewModel.storyViewerNotice.collectAsStateWithLifecycle()
  val searchResult by chatListViewModel.searchResult.collectAsStateWithLifecycle()
  val searchError by chatListViewModel.searchError.collectAsStateWithLifecycle()
  val isSearching by chatListViewModel.isSearching.collectAsStateWithLifecycle()
  val actionMessage by chatListViewModel.actionMessage.collectAsStateWithLifecycle()
  val storyToastMessage by chatListViewModel.storyToastMessage.collectAsStateWithLifecycle()
  val profileSubmitting by profileViewModel.isSubmitting.collectAsStateWithLifecycle()
  val profileError by profileViewModel.actionError.collectAsStateWithLifecycle()

  LaunchedEffect(currentUserId) {
    preferences.setSaveToGalleryDefault(myProfile.saveToGalleryDefault)
    preferences.setActiveNowEnabled(myProfile.activeNowEnabled)
    preferences.setShowOnlineStatus(myProfile.activeNowEnabled)
    preferences.setLastActiveEnabled(myProfile.lastActiveEnabled)
    preferences.setReadReceiptsEnabled(myProfile.readReceiptsEnabled)
  }

  val isConnected = isConnectedState.value
  val allChatsForSync = remember(chatsState) { (chatsState as? UiState.Success)?.data.orEmpty() }
  val activeMipChatForScaffold = remember(allChatsForSync) { allChatsForSync.firstOrNull { it.isMipActive } }
  val activeMipPartnerForSync = activeMipChatForScaffold?.partnerDisplayName
  val connectionsCountForSync = remember(allChatsForSync) {
    allChatsForSync.count { it.status == ChatRequestStatus.ACCEPTED && !it.isBlockedAny }
  }
  LaunchedEffect(myProfile, connectionsCountForSync, activeMipPartnerForSync, isConnected) {
    if (isConnected) {
      publicProfileRepo.syncOwnPublicProfile(
        profile = myProfile,
        connectionsCount = connectionsCountForSync,
        activeMipPartnerName = activeMipPartnerForSync,
      )
    }
  }

  var wasScaffoldOffline by remember(currentUserId) { mutableStateOf(!isConnected) }
  LaunchedEffect(isConnected) {
    if (!isConnected) {
      wasScaffoldOffline = true
    } else if (wasScaffoldOffline) {
      wasScaffoldOffline = false
      chatListViewModel.refreshStories(force = true)
    }
  }

  var partnerAvatarUrls by remember(currentUserId) { mutableStateOf<Map<String, String>>(emptyMap()) }
  LaunchedEffect(currentUserId) {
    val cachedAvatars = withContext(Dispatchers.IO) {
      offlineCache.loadAvatarUrls(currentUserId)
    }
    if (cachedAvatars.isNotEmpty()) {
      partnerAvatarUrls = cachedAvatars + partnerAvatarUrls
    }
  }
  val blockedPartnerUids = remember(allChatsForSync) {
    allChatsForSync.filter { it.isBlockedAny }.map { it.partnerUid }.toSet()
  }
  val avatarWatchUids = remember(allChatsForSync, callLogs, searchResult, blockedPartnerUids) {
    buildList {
      addAll(allChatsForSync.map { it.partnerUid })
      addAll(callLogs.map { it.peerUid })
      searchResult?.uid?.let { add(it) }
    }
      .filter {
        it.isNotBlank() &&
          it != currentUserId &&
          it !in blockedPartnerUids &&
          MioConstants.SAFE_ID_REGEX.matches(it)
      }
      .distinct()
      .sorted()
      .take(MioConstants.CHATS_QUERY_LIMIT.toInt())
  }
  val avatarWatchJobs = remember(currentUserId) { mutableMapOf<String, Job>() }
  DisposableEffect(currentUserId) {
    onDispose {
      avatarWatchJobs.values.forEach { it.cancel() }
      avatarWatchJobs.clear()
    }
  }
  LaunchedEffect(currentUserId, avatarWatchUids) {
    val targetSet = avatarWatchUids.toSet()
    val stale = avatarWatchJobs.keys.filter { it !in targetSet }
    for (uid in stale) {
      avatarWatchJobs.remove(uid)?.cancel()
    }
    for (uid in avatarWatchUids) {
      if (avatarWatchJobs.containsKey(uid)) continue
      avatarWatchJobs[uid] = scope.launch {
        publicProfileRepo.observePublicProfile(uid)
          .catch { /* Blocked or missing public profile falls back to cached/empty avatar URL */ }
          .collect { doc ->
            val url = doc?.resolvedAvatarUrl().orEmpty()
            if (url.isNotBlank() && partnerAvatarUrls[uid] != url) {
              val updated = partnerAvatarUrls + (uid to url)
              partnerAvatarUrls = updated
              withContext(Dispatchers.IO) {
                offlineCache.saveAvatarUrls(currentUserId, updated)
              }
            }
          }
      }
    }
  }

  val navigateToUserProfile: (String, String, String) -> Unit = remember(currentUserId, navController, scope, pagerState) {
    { targetUid, username, displayName ->
      if (targetUid == currentUserId) {
        if (navController.currentDestination?.route != MioRoutes.ROUTE_MAIN_TABS) {
          navController.popBackStack(MioRoutes.ROUTE_MAIN_TABS, inclusive = false)
        }
        tabPagerChannel.trySend(true to MioDiscreteTab.PROFILE.ordinal.toFloat())
      } else if (MioConstants.SAFE_ID_REGEX.matches(targetUid)) {
        navController.navigate(MioRoutes.otherProfile(targetUid, username, displayName)) {
          launchSingleTop = true
        }
      }
    }
  }

  var pendingOutgoingCall by remember { mutableStateOf<Pair<ChatThreadPreview, Boolean>?>(null) }
  var pendingIncomingAccept by remember { mutableStateOf<IncomingCallInvite?>(null) }
  var callPermissionNotice by remember { mutableStateOf<CallErrorNotice?>(null) }

  val incomingInvite by callManager.incomingInvite.collectAsStateWithLifecycle()
  val activeCall by callManager.activeCall.collectAsStateWithLifecycle()
  val isCallMinimized by CallSessionHolder.isCallMinimized.collectAsStateWithLifecycle()
  val callErrorNotice by callManager.callErrorNotice.collectAsStateWithLifecycle()

  val callPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestMultiplePermissions(),
  ) { grants ->
    val audioGranted = grants[Manifest.permission.RECORD_AUDIO] == true ||
      ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    val pendingOut = pendingOutgoingCall
    val pendingIn = pendingIncomingAccept
    pendingOutgoingCall = null
    pendingIncomingAccept = null

    if (pendingOut != null) {
      val (targetChat, isVideo) = pendingOut
      val cameraGranted = !isVideo || grants[Manifest.permission.CAMERA] == true ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
      if (audioGranted && cameraGranted) {
        callManager.startCall(
          callerProfile = myProfile,
          receiverId = targetChat.partnerUid,
          receiverName = targetChat.partnerDisplayName,
          receiverUsername = targetChat.partnerUsername,
          chatId = targetChat.chatId,
          isVideo = isVideo,
          receiverAvatarUrl = partnerAvatarUrls[targetChat.partnerUid].orEmpty(),
        )
      } else {
        callPermissionNotice = CallErrorNotice(
          callType = if (isVideo) CallType.VIDEO else CallType.AUDIO,
          message = if (isVideo) MioCopy.CALL_VIDEO_PERMISSION_REQUIRED else MioCopy.CALL_VOICE_PERMISSION_REQUIRED,
        )
      }
    } else if (pendingIn != null) {
      val isVideo = pendingIn.type == CallType.VIDEO
      val cameraGranted = !isVideo || grants[Manifest.permission.CAMERA] == true ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
      if (audioGranted && cameraGranted) {
        callManager.answerCall(pendingIn, currentUserId, partnerAvatarUrls[pendingIn.callerId].orEmpty())
      } else {
        callPermissionNotice = CallErrorNotice(
          callType = pendingIn.type,
          message = if (isVideo) MioCopy.CALL_VIDEO_PERMISSION_REQUIRED else MioCopy.CALL_VOICE_PERMISSION_REQUIRED,
        )
      }
    }
  }

  val bluetoothPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { _ -> }

  fun requestBluetoothPermissionIfNeeded() {
    if (
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
      ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
    ) {
      bluetoothPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
    }
  }

  fun launchCallWithPermissions(chat: ChatThreadPreview, isVideo: Boolean) {
    if (chat.isBlockedAny || chat.status != ChatRequestStatus.ACCEPTED) {
      callPermissionNotice = CallErrorNotice(
        callType = if (isVideo) CallType.VIDEO else CallType.AUDIO,
        message = if (isVideo) MioCopy.CALL_VIDEO_CONNECTION_FAILED else MioCopy.CALL_VOICE_CONNECTION_FAILED,
      )
      return
    }
    val needed = buildList {
      if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
        add(Manifest.permission.RECORD_AUDIO)
      }
      if (isVideo && ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
        add(Manifest.permission.CAMERA)
      }
    }
    if (needed.isEmpty()) {
      requestBluetoothPermissionIfNeeded()
      callManager.startCall(
        callerProfile = myProfile,
        receiverId = chat.partnerUid,
        receiverName = chat.partnerDisplayName,
        receiverUsername = chat.partnerUsername,
        chatId = chat.chatId,
        isVideo = isVideo,
        receiverAvatarUrl = partnerAvatarUrls[chat.partnerUid].orEmpty(),
      )
    } else {
      pendingIncomingAccept = null
      pendingOutgoingCall = chat to isVideo
      val allRequested = if (
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
      ) {
        needed + Manifest.permission.BLUETOOTH_CONNECT
      } else {
        needed
      }
      callPermissionLauncher.launch(allRequested.toTypedArray())
    }
  }

  fun answerCallWithPermissions(invite: IncomingCallInvite) {
    val isVideo = invite.type == CallType.VIDEO
    val needed = buildList {
      if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
        add(Manifest.permission.RECORD_AUDIO)
      }
      if (isVideo && ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
        add(Manifest.permission.CAMERA)
      }
    }
    if (needed.isEmpty()) {
      requestBluetoothPermissionIfNeeded()
      callManager.answerCall(invite, currentUserId, partnerAvatarUrls[invite.callerId].orEmpty())
    } else {
      pendingOutgoingCall = null
      pendingIncomingAccept = invite
      val allRequested = if (
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
      ) {
        needed + Manifest.permission.BLUETOOTH_CONNECT
      } else {
        needed
      }
      callPermissionLauncher.launch(allRequested.toTypedArray())
    }
  }

  val notificationPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { _ -> }

  var requestedNotifPromptThisSession by rememberSaveable(currentUserId) { mutableStateOf(false) }
  LaunchedEffect(currentUserId) {
    callManager.startIncomingCallListener(currentUserId)
    if (
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
      !requestedNotifPromptThisSession &&
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) {
      requestedNotifPromptThisSession = true
      notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
  }

  LaunchedEffect(currentUserId, settings.pendingFcmToken, myProfile.fcmToken, isConnected) {
    if (!isConnected) return@LaunchedEffect
    val pending = settings.pendingFcmToken
    if (pending.isNotBlank() && pending != myProfile.fcmToken) {
      profileViewModel.syncFcmToken(pending)
    }
    val freshToken = runCatching {
      FirebaseMessaging.getInstance().token.await()
    }.getOrNull()?.trim().orEmpty()
    if (freshToken.isNotBlank()) {
      if (freshToken != settings.pendingFcmToken) {
        preferences.setPendingFcmToken(freshToken)
      }
      if (freshToken != myProfile.fcmToken) {
        profileViewModel.syncFcmToken(freshToken)
      }
    }
  }

  LaunchedEffect(pendingIncomingCallAction, activeCall) {
    val action = pendingIncomingCallAction ?: return@LaunchedEffect
    MioNotificationHelper.cancelIncomingCallNotification(context)
    if (activeCall == null) {
      if (action.autoAnswer) {
        answerCallWithPermissions(action.invite)
      } else {
        callManager.presentIncomingInviteFromPush(action.invite)
      }
    }
    onConsumePendingIncomingCallAction()
  }

  DisposableEffect(activeCall?.callId) {
    val activeId = activeCall?.callId
    if (activeId == null) {
      onDispose {}
    } else {
      val bindIntent = Intent(context, MioCallForegroundService::class.java)
      var isBound = false
      val conn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) = Unit
        override fun onServiceDisconnected(name: ComponentName?) = Unit
      }
      isBound = runCatching {
        context.bindService(bindIntent, conn, Context.BIND_AUTO_CREATE)
      }.getOrDefault(false)
      onDispose {
        if (isBound) {
          runCatching { context.unbindService(conn) }
        }
      }
    }
  }

  val lifecycleOwner = LocalLifecycleOwner.current
  val persistedPresenceSettings by remember(preferences) {
    preferences.settings.map {
      (it.activeNowEnabled && it.showOnlineStatus) to it.lastActiveEnabled
    }
  }.collectAsStateWithLifecycle(initialValue = null)

  LaunchedEffect(currentUserId, persistedPresenceSettings, isConnected) {
    if (!isConnected) return@LaunchedEffect
    val (activeNow, lastActive) = persistedPresenceSettings ?: return@LaunchedEffect
    presenceService.bindPresence(
      myUid = currentUserId,
      activeNowEnabled = activeNow,
      lastActiveEnabled = lastActive,
    )
  }

  DisposableEffect(lifecycleOwner, currentUserId, persistedPresenceSettings) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_START -> {
          ActiveChatTracker.setAppForegrounded(true)
          callManager.onAppForegrounded()
          val pair = persistedPresenceSettings
          if (pair != null) {
            presenceService.bindPresence(
              myUid = currentUserId,
              activeNowEnabled = pair.first,
              lastActiveEnabled = pair.second,
            )
          }
        }
        Lifecycle.Event.ON_STOP -> {
          val rotating = (context as? ComponentActivity)?.isChangingConfigurations == true
          if (!rotating) {
            ActiveChatTracker.setAppForegrounded(false)
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            val isScreenInteractive = pm?.isInteractive ?: true
            callManager.onAppBackgrounded(isScreenInteractive = isScreenInteractive)
            val pair = persistedPresenceSettings
            if (pair != null) {
              val handler = CoroutineExceptionHandler { _, _ -> }
              CoroutineScope(Dispatchers.IO + NonCancellable + handler).launch {
                runCatching {
                  presenceService.goOfflineAndClear(
                    myUid = currentUserId,
                    removeNode = !pair.second,
                  )
                }
              }
            }
          }
        }
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      ActiveChatTracker.setAppForegrounded(false)
      lifecycleOwner.lifecycle.removeObserver(observer)
    }
  }

  LaunchedEffect(activeCall, isCallMinimized, incomingInvite, pendingIncomingCallAction) {
    val hasActiveCall = activeCall != null
    val hasIncomingRing = incomingInvite != null || pendingIncomingCallAction != null
    val hasCallOrRing = hasActiveCall || hasIncomingRing
    val keepScreenOnForVideo = activeCall?.let {
      it.type == CallType.VIDEO && it.isCameraEnabled && !isCallMinimized
    } == true
    onCallWakeStateChanged(
      hasCallOrRing,
      keepScreenOnForVideo,
      hasCallOrRing,
      hasIncomingRing,
    )
  }

  DisposableEffect(Unit) {
    onDispose {
      onCallWakeStateChanged(false, false, false, false)
    }
  }

  LaunchedEffect(pendingOpenActiveCall) {
    if (pendingOpenActiveCall) {
      CallSessionHolder.setMinimized(false)
      onConsumePendingOpenActiveCall()
    }
  }

  LaunchedEffect(pendingChatId) {
    if (!pendingChatId.isNullOrBlank() && MioConstants.SAFE_ID_REGEX.matches(pendingChatId)) {
      if (activeCall != null) {
        CallSessionHolder.setMinimized(true)
      }
      navController.navigate(MioRoutes.chatDetail(pendingChatId)) {
        launchSingleTop = true
      }
      onConsumePendingChatId()
    }
  }

  val totalUnreadCount = (chatsState as? UiState.Success)?.data
    ?.sumOf { it.unreadCount } ?: 0
  val pendingInviteCount = (chatsState as? UiState.Success)?.data
    ?.count { it.status == ChatRequestStatus.PENDING && it.initiatorUid != currentUserId } ?: 0
  val chatBadgeCount = totalUnreadCount + pendingInviteCount

  var openConnectDialogState by rememberSaveable { mutableStateOf(false) }
  var viewingStoryOwnerUid by rememberSaveable { mutableStateOf<String?>(null) }

  val isOnMainTabs = currentRoute == MioRoutes.ROUTE_MAIN_TABS || currentRoute == null
  val activeTab = pagerTabs[pagerState.currentPage.coerceIn(0, pagerTabs.lastIndex)]
  val showChrome = isOnMainTabs || currentRoute == MioRoutes.ROUTE_OTHER_PROFILE

  val currentActiveCall = activeCall
  val showMinimizedBanner = currentActiveCall != null && isCallMinimized
  val momentOverlayController = remember { MomentOverlayController() }
  LaunchedEffect(isOnMainTabs, pagerState.currentPage, currentRoute) {
    val onProfileSurface = (isOnMainTabs && activeTab == MioDiscreteTab.PROFILE) ||
      currentRoute == MioRoutes.ROUTE_OTHER_PROFILE
    if (!onProfileSurface) {
      momentOverlayController.clear()
    }
  }

  val screenBackdropLayer = rememberGraphicsLayer()
  var backdropOriginInRoot by remember { mutableStateOf(Offset.Zero) }

  CompositionLocalProvider(LocalMomentOverlayController provides momentOverlayController) {
  Box(modifier = Modifier.fillMaxSize()) {
    Column(modifier = Modifier.fillMaxSize()) {
      if (showMinimizedBanner && currentActiveCall != null) {
        MinimizedCallBanner(
          callState = currentActiveCall,
          onExpand = { CallSessionHolder.setMinimized(false) },
          onToggleMic = { callManager.toggleMicMute() },
          onEndCall = { callManager.endCall(CallStatus.ENDED) },
          modifier = Modifier.background(MioColors.PureBlack),
        )
      }
      Scaffold(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth()
          .then(if (showMinimizedBanner) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier),
        containerColor = MioColors.PlumBase,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    bottomBar = {
      if (showChrome) {
        MioDiscreteBottomBar(
          currentRoute = if (isOnMainTabs) activeTab.route else currentRoute,
          chatBadgeCount = chatBadgeCount,
          backdropLayer = screenBackdropLayer,
          backdropOriginInRoot = backdropOriginInRoot,
          pagerPosition = if (isOnMainTabs) {
            (pagerState.currentPage + pagerState.currentPageOffsetFraction)
              .coerceIn(0f, (pagerTabs.size - 1).toFloat())
          } else {
            null
          },
          isPagerScrolling = isOnMainTabs && pagerState.isScrollInProgress,
          onScrubTabFraction = if (isOnMainTabs) {
            { fraction -> tabPagerChannel.trySend(false to fraction) }
          } else {
            null
          },
          onTabSelected = { tab ->
            if (currentRoute != MioRoutes.ROUTE_MAIN_TABS) {
              navController.popBackStack(MioRoutes.ROUTE_MAIN_TABS, inclusive = false)
            }
            tabPagerChannel.trySend(true to tab.ordinal.toFloat())
          },
        )
      }
    },
  ) { innerPadding ->
    var profileUploadError by rememberSaveable { mutableStateOf<String?>(null) }
    val onOpenChatFromList = remember(context, navController, chatListViewModel) {
      { chatId: String, fromCircle: Boolean ->
        chatListViewModel.clearManualUnreadOnOpen(chatId)
        MioNotificationHelper.cancelMessageNotification(context, chatId)
        navController.navigate(MioRoutes.chatDetail(chatId, fromCircle)) {
          launchSingleTop = true
        }
      }
    }
    val onOpenChatFromTab = remember(context, navController) {
      { chatId: String ->
        MioNotificationHelper.cancelMessageNotification(context, chatId)
        navController.navigate(MioRoutes.chatDetail(chatId)) {
          launchSingleTop = true
        }
      }
    }
    Box(
      modifier = Modifier
        .fillMaxSize()
        .onGloballyPositioned { coords ->
          backdropOriginInRoot = coords.positionInRoot()
        }
        .drawWithContent {
          if (showChrome && size.width >= 1f && size.height >= 1f) {
            screenBackdropLayer.record {
              this@drawWithContent.drawContent()
            }
            if (screenBackdropLayer.size.width > 0 && screenBackdropLayer.size.height > 0) {
              drawLayer(screenBackdropLayer)
            } else {
              drawContent()
            }
          } else {
            drawContent()
          }
        },
    ) {
      NavHost(
      navController = navController,
      startDestination = MioRoutes.ROUTE_MAIN_TABS,
      modifier = Modifier.fillMaxSize(),
      enterTransition = {
        slideInHorizontally(
          animationSpec = tween(durationMillis = MioMotion.standardMs, easing = FastOutSlowInEasing),
          initialOffsetX = { fullWidth -> fullWidth },
        )
      },
      exitTransition = {
        slideOutHorizontally(
          animationSpec = tween(durationMillis = MioMotion.standardMs, easing = FastOutSlowInEasing),
          targetOffsetX = { fullWidth -> -fullWidth / 4 },
        )
      },
      popEnterTransition = {
        slideInHorizontally(
          animationSpec = tween(durationMillis = MioMotion.standardMs, easing = FastOutSlowInEasing),
          initialOffsetX = { fullWidth -> -fullWidth / 4 },
        )
      },
      popExitTransition = {
        slideOutHorizontally(
          animationSpec = tween(durationMillis = MioMotion.standardMs, easing = FastOutSlowInEasing),
          targetOffsetX = { fullWidth -> fullWidth },
        )
      },
    ) {
      composable(MioRoutes.ROUTE_MAIN_TABS) {
        BackHandler(enabled = pagerState.currentPage != 0) {
          tabPagerChannel.trySend(true to 0f)
        }
        HorizontalPager(
          state = pagerState,
          beyondViewportPageCount = 3,
          key = { pagerTabs[it].route },
          modifier = Modifier.fillMaxSize(),
        ) { page ->
          when (pagerTabs[page]) {
            MioDiscreteTab.CHAT -> {
        ChatListScreen(
          myProfile = myProfile,
          chatsState = chatsState,
          storyGroups = storyGroups,
          partnerAvatarUrls = partnerAvatarUrls,
          storyViews = storyViews,
          storyViewRecords = storyViewRecords,
          storyViewerProfiles = storyViewerProfiles,
          onRecordStoryView = { story -> chatListViewModel.recordStoryView(story, myProfile) },
          onObserveActiveStory = { story -> chatListViewModel.observeActiveStory(story) },
          storyUploadStage = storyUploadStage,
          storyUploadError = storyUploadError,
          storyViewerNotice = storyViewerNotice,
          storyToastMessage = storyToastMessage,
          saveToGalleryDefault = settings.saveToGalleryDefault,
          searchResult = searchResult,
          searchError = searchError,
          isSearching = isSearching,
          actionMessage = actionMessage,
          chatWallpaperPath = settings.chatWallpaperPath,
          contentPadding = innerPadding,
          unreadNotificationCount = unreadNotificationCount,
          chatMetaMap = chatMetaMap,
          onTogglePinChat = { chatId -> chatListViewModel.togglePinChat(chatId) },
          onToggleManualUnread = { chatId, currentlyUnread ->
            chatListViewModel.toggleManualUnread(chatId, currentlyUnread)
          },
          onMuteMessages = { chatId, duration -> chatListViewModel.muteChatMessages(chatId, duration) },
          onUnmuteMessages = { chatId -> chatListViewModel.unmuteChatMessages(chatId) },
          onMuteCalls = { chatId, duration -> chatListViewModel.muteChatCalls(chatId, duration) },
          onUnmuteCalls = { chatId -> chatListViewModel.unmuteChatCalls(chatId) },
          onSetReminder = { chatId, preset -> chatListViewModel.setChatReminder(chatId, preset) },
          onClearReminder = { chatId -> chatListViewModel.clearChatReminder(chatId) },
          onShortcutFeedback = { msg -> chatListViewModel.showActionMessage(msg) },
          onOpenNotifications = {
            navController.navigate(MioRoutes.ROUTE_NOTIFICATIONS) {
              launchSingleTop = true
            }
          },
          initialOpenConnectDialog = openConnectDialogState,
          onConnectDialogDismissed = { openConnectDialogState = false },
          onOpenChat = onOpenChatFromList,
          onOpenUserProfile = navigateToUserProfile,
          onDeleteChatHistory = { chat ->
            MioNotificationHelper.cancelMessageNotification(context, chat.chatId)
            chatListViewModel.clearChatHistory(chat)
          },
          onSearchExactUsername = { query -> chatListViewModel.searchExactUsername(query) },
          onClearSearch = { chatListViewModel.clearSearch() },
          onSendChatRequest = { target ->
            chatListViewModel.sendChatRequest(myProfile, target) { chatId ->
              navController.navigate(MioRoutes.chatDetail(chatId))
            }
          },
          onRespondToRequest = { chatId, accept ->
            chatListViewModel.respondToRequest(chatId, accept)
          },
          onPostStory = { uri, onDone ->
            chatListViewModel.postStory(
              context = context,
              imageUri = uri,
              myProfile = myProfile,
              saveToGalleryDefault = settings.saveToGalleryDefault,
              onDone = onDone,
            )
          },
          onInvalidStoryFormat = { msg -> chatListViewModel.showStoryToast(msg) },
          onToggleStoryLike = { story -> chatListViewModel.toggleStoryLike(story, myProfile) },
          onDeleteStory = { story -> chatListViewModel.deleteStory(story) },
          onSendStoryReply = { story, replyText ->
            chatListViewModel.replyToStory(story, myProfile, replyText)
          },
          onClearStoryViewerNotice = { chatListViewModel.clearStoryViewerNotice() },
          onClearStoryToast = { chatListViewModel.clearStoryToast() },
          onClearStoryUploadError = { chatListViewModel.clearStoryUploadError() },
          onRefreshStories = { chatListViewModel.refreshStories() },
          onOpenStoryGroup = { ownerUid -> viewingStoryOwnerUid = ownerUid },
          onRetry = { chatListReloadTick++ },
          onDismissActionMessage = { chatListViewModel.clearActionMessage() },
        )
            }

            MioDiscreteTab.SEARCH -> {
        SearchScreen(
          myProfile = myProfile,
          searchResult = searchResult,
          searchError = searchError,
          isSearching = isSearching,
          contentPadding = innerPadding,
          onSearchExactUsername = { query -> chatListViewModel.searchExactUsername(query) },
          onClearSearch = { chatListViewModel.clearSearch() },
          onSendChatRequest = { target ->
            chatListViewModel.sendChatRequest(myProfile, target) { chatId ->
              navController.navigate(MioRoutes.chatDetail(chatId))
            }
          },
          onOpenChat = onOpenChatFromTab,
          onOpenUserProfile = navigateToUserProfile,
          existingChats = allChatsForSync,
          partnerAvatarUrls = partnerAvatarUrls,
        )
            }

            MioDiscreteTab.CALLS -> {
        CallsScreen(
          callLogs = callLogs,
          chatsState = chatsState,
          storyGroups = storyGroups,
          partnerAvatarUrls = partnerAvatarUrls,
          contentPadding = innerPadding,
          onStartCall = { chat, isVideo ->
            launchCallWithPermissions(chat, isVideo = isVideo)
          },
          onOpenChat = onOpenChatFromTab,
          onOpenUserProfile = navigateToUserProfile,
          onDeleteCallLogIds = { ids ->
            scope.launch(Dispatchers.IO) {
              localCallLogDao.deleteByIds(ids, currentUserId)
            }
          },
          onClearAllCallLogs = {
            scope.launch(Dispatchers.IO) {
              localCallLogDao.deleteAllForUser(currentUserId)
            }
          },
          onRetryChats = { chatListReloadTick++ },
          isPageActive = isOnMainTabs && pagerState.currentPage == MioDiscreteTab.CALLS.ordinal,
        )
            }

            MioDiscreteTab.PROFILE -> {
        SettingsScreen(
          profile = myProfile,
          keyFingerprint = keyFingerprint,
          settings = settings,
          blockedUsers = blockedUsers,
          activeMipPartnerName = activeMipPartnerForSync,
          connectionsCount = connectionsCountForSync,
          moments = ownMoments,
          isSubmitting = profileSubmitting,
          actionError = profileUploadError ?: profileError,
          contentPadding = innerPadding,
          onAddMoment = { momentId, localPath, preparedUpload, caption ->
            val result = momentsRepo.uploadAndCreateMomentFromFile(
              profile = myProfile,
              momentId = momentId,
              file = preparedUpload.file,
              fileName = preparedUpload.uploadFileName,
              mimeType = preparedUpload.mimeType,
              caption = caption,
            )
            result.fold(
              onSuccess = { created ->
                withContext(Dispatchers.IO) {
                  localMomentDao.insert(
                    LocalMomentEntity(
                      id = created.id,
                      ownerUid = currentUserId,
                      imagePath = localPath,
                      caption = created.caption,
                      createdAtMs = created.createdAtMs,
                    )
                  )
                }
                Result.success(Unit)
              },
              onFailure = { err ->
                withContext(Dispatchers.IO) {
                  runCatching { File(localPath).delete() }
                }
                Result.failure(err)
              },
            )
          },
          onDeleteMoment = { moment ->
            scope.launch(Dispatchers.IO) {
              momentsRepo.deleteMoment(moment.id)
              localMomentDao.deleteById(moment.id, currentUserId)
              if (moment.localImagePath.isNotBlank()) {
                runCatching { File(moment.localImagePath).delete() }
              }
            }
          },
          onUploadProfilePhoto = { preparedUpload ->
            profileUploadError = null
            publicProfileRepo.uploadProfilePhotoFile(
              uid = currentUserId,
              file = preparedUpload.file,
              fileName = preparedUpload.uploadFileName,
              mimeType = preparedUpload.mimeType,
            )
          },
          onUploadProfileBanner = { preparedUpload ->
            profileUploadError = null
            publicProfileRepo.uploadProfileBannerFile(
              uid = currentUserId,
              file = preparedUpload.file,
              fileName = preparedUpload.uploadFileName,
              mimeType = preparedUpload.mimeType,
            )
          },
          onUpdateDisplayName = { newName ->
            profileViewModel.updateDisplayName(myProfile.username, newName)
          },
          onUpdateProfile = { displayName, bio, photoUrl ->
            profileViewModel.updateProfile(displayName, bio, photoUrl)
          },
          onChangeUsername = { oldName, newName, onSuccess ->
            profileViewModel.changeUsername(oldName, newName, onSuccess)
          },
          onCheckUsername = { username, callback ->
            profileViewModel.checkUsernameAvailability(username, callback)
          },
          onUnblockUser = { blockedUid ->
            scope.launch { chatRepo.unblockUserRecord(currentUserId, blockedUid) }
          },
          onUnlinkMip = {
            val activeMip = activeMipChatForScaffold
            if (activeMip != null) {
              scope.launch {
                val db = FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))
                val mipRepo = FirebaseMipRepository(db, cryptoService)
                mipRepo.unlinkMip(activeMip.chatId, myProfile)
              }
            }
          },
          onToggleHaptics = { enabled ->
            scope.launch { preferences.setHapticsEnabled(enabled) }
          },
          onToggleSounds = { enabled ->
            scope.launch { preferences.setSoundsEnabled(enabled) }
          },
          onToggleShowOnlineStatus = { enabled ->
            scope.launch {
              preferences.setShowOnlineStatus(enabled)
              preferences.setActiveNowEnabled(enabled)
              profileViewModel.updatePresenceAndReceiptSettings(
                activeNowEnabled = enabled,
                lastActiveEnabled = settings.lastActiveEnabled,
                readReceiptsEnabled = settings.readReceiptsEnabled,
              )
            }
          },
          onSetWallpaperPath = { path ->
            scope.launch { preferences.setChatWallpaperPath(path) }
          },
          onSetBio = { bio ->
            scope.launch { preferences.setBio(bio) }
          },
          onSetProfilePhotoPath = { path ->
            scope.launch { preferences.setProfilePhotoPath(path) }
          },
          onSetProfileBannerPath = { path ->
            scope.launch { preferences.setProfileBannerPath(path) }
          },
          onSetLastActiveEnabled = { enabled ->
            scope.launch {
              preferences.setLastActiveEnabled(enabled)
              profileViewModel.updatePresenceAndReceiptSettings(
                activeNowEnabled = settings.activeNowEnabled,
                lastActiveEnabled = enabled,
                readReceiptsEnabled = settings.readReceiptsEnabled,
              )
            }
          },
          onSetActiveNowEnabled = { enabled ->
            scope.launch {
              preferences.setActiveNowEnabled(enabled)
              preferences.setShowOnlineStatus(enabled)
              profileViewModel.updatePresenceAndReceiptSettings(
                activeNowEnabled = enabled,
                lastActiveEnabled = settings.lastActiveEnabled,
                readReceiptsEnabled = settings.readReceiptsEnabled,
              )
            }
          },
          onSetReadReceiptsEnabled = { enabled ->
            scope.launch {
              preferences.setReadReceiptsEnabled(enabled)
              profileViewModel.updatePresenceAndReceiptSettings(
                activeNowEnabled = settings.activeNowEnabled,
                lastActiveEnabled = settings.lastActiveEnabled,
                readReceiptsEnabled = enabled,
              )
            }
          },
          onSetTypingIndicatorEnabled = { enabled ->
            scope.launch { preferences.setTypingIndicatorEnabled(enabled) }
          },
          onSetWhoCanMessageMe = { mode ->
            scope.launch { preferences.setWhoCanMessageMe(mode) }
          },
          onToggleRestrictedUsername = { username ->
            scope.launch { preferences.toggleRestrictedUsername(username) }
          },
          onSetDisappearingTimer = { timer ->
            scope.launch { preferences.setDisappearingTimer(timer) }
          },
          onSetScheduledMessagesEnabled = { enabled ->
            scope.launch { preferences.setScheduledMessagesEnabled(enabled) }
          },
          onSetMediaAutoDownload = { mode ->
            scope.launch { preferences.setMediaAutoDownload(mode) }
          },
          onSetWhoCanCallMe = { mode ->
            scope.launch { preferences.setWhoCanCallMe(mode) }
          },
          onSetCallDataSaverEnabled = { enabled ->
            scope.launch { preferences.setCallDataSaverEnabled(enabled) }
          },
          onSetCallRingtone = { ringtone ->
            scope.launch { preferences.setCallRingtone(ringtone) }
          },
          onSetNotificationsEnabled = { enabled ->
            scope.launch {
              preferences.setNotificationsEnabled(enabled)
              profileViewModel.updateNotificationPreferences(
                notificationsEnabled = enabled,
                callNotificationsEnabled = settings.callNotificationsEnabled,
              )
            }
          },
          onSetCallNotificationsEnabled = { enabled ->
            scope.launch {
              preferences.setCallNotificationsEnabled(enabled)
              profileViewModel.updateNotificationPreferences(
                notificationsEnabled = settings.notificationsEnabled,
                callNotificationsEnabled = enabled,
              )
            }
          },
          onSetMipNotificationSounds = { enabled ->
            scope.launch { preferences.setMipNotificationSounds(enabled) }
          },
          onSetMipRingtoneSounds = { enabled ->
            scope.launch { preferences.setMipRingtoneSounds(enabled) }
          },
          onSetMipHelloTune = { enabled ->
            scope.launch { preferences.setMipHelloTune(enabled) }
          },
          onSetAppLockEnabled = { enabled ->
            scope.launch { preferences.setAppLockEnabled(enabled) }
          },
          onSetAppLockType = { type ->
            scope.launch { preferences.setAppLockType(type) }
          },
          onSetAppLockPin = { pin ->
            scope.launch { preferences.setAppLockPin(pin) }
          },
          onOpenPrivacy = { navController.navigate(MioRoutes.ROUTE_PRIVACY) },
          onOpenTerms = { navController.navigate(MioRoutes.ROUTE_TERMS) },
          onSignOut = onSignOut,
          onDeleteAccount = {
            profileViewModel.deleteAccount(myProfile.username) {
              scope.launch(Dispatchers.IO) {
                localMomentDao.deleteAllForUser(currentUserId)
                localCallLogDao.deleteAllForUser(currentUserId)
                offlineCache.clearUser(currentUserId)
                runCatching { File(context.filesDir, "moments/$currentUserId").deleteRecursively() }
              }
              onSignOut()
            }
          },
          onToggleIsPrivate = { isPrivate ->
            profileViewModel.updatePrivacy(isPrivate)
          },
          onSetSaveToGalleryDefault = { enabled ->
            scope.launch {
              preferences.setSaveToGalleryDefault(enabled)
              profileViewModel.updateSaveToGalleryDefault(enabled)
            }
          },
          onOpenEditProfile = {
            profileViewModel.clearError()
            navController.navigate(MioRoutes.ROUTE_EDIT_PROFILE) { launchSingleTop = true }
          },
          onOpenCategoryPicker = {
            profileViewModel.clearError()
            navController.navigate(MioRoutes.ROUTE_CATEGORY_PICKER) { launchSingleTop = true }
          },
          isPageActive = isOnMainTabs && pagerState.currentPage == MioDiscreteTab.PROFILE.ordinal,
        )
            }
          }
        }
      }

          composable(
            route = MioRoutes.ROUTE_CHAT_DETAIL,
            arguments = listOf(
              navArgument("chatId") { type = NavType.StringType },
              navArgument("fromCircle") {
                type = NavType.BoolType
                defaultValue = false
              },
            ),
          ) { backStackEntry ->
            val rawChatId = backStackEntry.arguments?.getString("chatId").orEmpty()
            val chatId = rawChatId.takeIf { MioConstants.SAFE_ID_REGEX.matches(it) }.orEmpty()
            val fromCircle = backStackEntry.arguments?.getBoolean("fromCircle") ?: false
            var detailReloadTick by remember { mutableIntStateOf(0) }

            DisposableEffect(chatId) {
              ActiveChatTracker.setActiveChatId(chatId)
              onDispose {
                if (ActiveChatTracker.activeChatId == chatId) {
                  ActiveChatTracker.setActiveChatId(null)
                }
              }
            }

            val detailViewModel: ChatDetailViewModel = viewModel(
              key = "${currentUserId}_chat_${chatId}_$detailReloadTick",
              factory = viewModelFactory {
                initializer {
                  val app = checkNotNull(this[APPLICATION_KEY])
                  val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                  val crypto = EcdhAesCryptoService(app)
                  val dao = MioDatabase.getInstance(app).localMessageDao()
                  val prefs = MioPreferences(app)
                  ChatDetailViewModel(
                    chatService = FirebaseChatRepository(
                      db,
                      crypto,
                      dao,
                      settingsStore = prefs,
                      filesDir = app.filesDir,
                    ),
                    presenceService = presenceService,
                    mipService = FirebaseMipRepository(db, crypto),
                    moodFeedbackManager = moodFeedbackManager,
                    preferences = prefs,
                    chatId = chatId,
                    currentUserId = currentUserId,
                    offlineCache = offlineCache,
                  )
                }
              },
            )

            val chatState by detailViewModel.chatState.collectAsStateWithLifecycle()
            val messagesState by detailViewModel.messagesState.collectAsStateWithLifecycle()
            val replyQuote by detailViewModel.replyQuote.collectAsStateWithLifecycle()
            val selectedMood by detailViewModel.selectedMood.collectAsStateWithLifecycle()
            val editingMessage by detailViewModel.editingMessage.collectAsStateWithLifecycle()
            val bannerNotice by detailViewModel.bannerNotice.collectAsStateWithLifecycle()
            val readReceiptsEnabled by detailViewModel.readReceiptsEnabled.collectAsStateWithLifecycle()
            val favoriteReactionEmojis by detailViewModel.favoriteReactionEmojis.collectAsStateWithLifecycle()

            val resolvedChatPartnerUid = (chatState as? UiState.Success)?.data?.partnerUid
              ?: allChatsForSync.firstOrNull { it.chatId == chatId }?.partnerUid
              ?: ""
            val resolvedDetailAvatar = partnerAvatarUrls[resolvedChatPartnerUid].orEmpty()
              .ifBlank { storyGroups.firstOrNull { it.ownerUid == resolvedChatPartnerUid }?.ownerAvatarUrl.orEmpty() }

            val partnerStoryGroup = storyGroups.firstOrNull { it.ownerUid == resolvedChatPartnerUid }
            val partnerHasUnviewedStory = partnerStoryGroup != null &&
              partnerStoryGroup.stories.isNotEmpty() &&
              !partnerStoryGroup.stories.all { story ->
                story.ownerUid == myProfile.uid || storyViews[story.id]?.contains(myProfile.uid) == true
              }

            ChatDetailScreen(
              myProfile = myProfile,
              chatState = chatState,
              messagesState = messagesState,
              replyQuote = replyQuote,
              selectedMood = selectedMood,
              editingMessage = editingMessage,
              bannerNotice = bannerNotice,
              readReceiptsEnabled = readReceiptsEnabled,
              favoriteReactionEmojis = favoriteReactionEmojis,
              useWallpaperMode = fromCircle,
              chatWallpaperPath = settings.chatWallpaperPath,
              partnerAvatarUrl = resolvedDetailAvatar,
              partnerHasUnviewedStory = partnerHasUnviewedStory,
              onBack = { navController.popBackStack() },
              onTextChanged = { text -> detailViewModel.onComposerTextChanged(text) },
              onClearTyping = { detailViewModel.clearTypingIndicator() },
              onSendMessage = { chat, text -> detailViewModel.sendMessage(chat, myProfile, text) },
              onRetryFailedMessage = { chat, msgId ->
                detailViewModel.retryFailedMessage(chat, myProfile, msgId)
              },
              onSetReplyQuote = { msg, partnerName ->
                detailViewModel.setReplyQuote(msg, myProfile.displayName, partnerName)
              },
              onClearReplyQuote = { detailViewModel.clearReplyQuote() },
              onStartEditing = { msg -> detailViewModel.startEditingMessage(msg) },
              onCancelEditing = { detailViewModel.cancelEditingMessage() },
              onSaveEdit = { chat, targetMsg, newText ->
                detailViewModel.saveEditedMessage(chat, targetMsg, newText)
              },
              onSelectMood = { mood -> detailViewModel.selectMood(mood) },
              onToggleReaction = { msgId, emoji -> detailViewModel.toggleReaction(msgId, emoji) },
              onUpdateFavoriteReactionEmojis = { emojis ->
                detailViewModel.updateFavoriteReactionEmojis(emojis)
              },
              onDeleteForMe = { msgId -> detailViewModel.deleteForMe(msgId) },
              onDeleteForEveryone = { msgId -> detailViewModel.deleteForEveryone(msgId) },
              onClearChat = { chat ->
                MioNotificationHelper.cancelMessageNotification(context, chat.chatId)
                detailViewModel.clearChatHistory(chat)
              },
              onRespondToChatInvite = { accept -> detailViewModel.respondToChatInvite(accept) },
              onBlockPartner = { chat -> detailViewModel.blockPartner(chat) },
              onUnblockPartner = { chat -> detailViewModel.unblockPartner(chat) },
              onReportPartner = { chat, reason, excerpt ->
                detailViewModel.reportPartner(chat, reason, excerpt)
              },
              onSendMipLetter = { chat, note, onDone ->
                detailViewModel.sendMipLetter(chat, myProfile, note, onDone)
              },
              onRespondToMip = { chat, accept -> detailViewModel.respondToMip(chat, myProfile, accept) },
              onStartAudioCall = { chat -> launchCallWithPermissions(chat, isVideo = false) },
              onStartVideoCall = { chat -> launchCallWithPermissions(chat, isVideo = true) },
              onOpenUserProfile = navigateToUserProfile,
              onDismissBanner = { detailViewModel.clearBannerNotice() },
              onRetry = { detailReloadTick++ },
              onSendVoiceNote = { chat, file -> detailViewModel.sendVoiceNote(chat, myProfile, file) },
            )
          }

          composable(
            route = MioRoutes.ROUTE_OTHER_PROFILE,
            arguments = listOf(
              navArgument("targetUid") { type = NavType.StringType },
              navArgument("username") {
                type = NavType.StringType
                defaultValue = ""
              },
              navArgument("displayName") {
                type = NavType.StringType
                defaultValue = ""
              },
            ),
          ) { backStackEntry ->
            val rawUid = Uri.decode(backStackEntry.arguments?.getString("targetUid").orEmpty())
            val safeUid = rawUid.takeIf { MioConstants.SAFE_ID_REGEX.matches(it) }.orEmpty()
            val fallbackUsername = Uri.decode(backStackEntry.arguments?.getString("username").orEmpty())
            val fallbackDisplayName = Uri.decode(backStackEntry.arguments?.getString("displayName").orEmpty())
            var profileReloadTick by remember { mutableIntStateOf(0) }

            val otherProfileViewModel: OtherUserProfileViewModel = viewModel(
              key = "${currentUserId}_other_${safeUid}_$profileReloadTick",
              factory = viewModelFactory {
                initializer {
                  OtherUserProfileViewModel(
                    publicProfileService = publicProfileRepo,
                    momentsService = momentsRepo,
                    chatService = chatRepo,
                    presenceService = presenceService,
                    myProfile = myProfile,
                    targetUid = safeUid,
                    fallbackUsername = fallbackUsername,
                    fallbackDisplayName = fallbackDisplayName,
                    preferences = preferences,
                  )
                }
              },
            )
            val uiState by otherProfileViewModel.uiState.collectAsStateWithLifecycle()

            OtherUserProfileScreen(
              uiState = uiState,
              isSelfProfile = safeUid == currentUserId,
              contentPadding = innerPadding,
              onBack = { navController.popBackStack() },
              onAddFriend = { otherProfileViewModel.sendFriendRequest() },
              onCancelRequest = { otherProfileViewModel.cancelFriendRequest() },
              onAcceptRequest = { otherProfileViewModel.acceptFriendRequest() },
              onRemoveFriend = { otherProfileViewModel.removeFriend() },
              onUnblockUser = { otherProfileViewModel.unblockUser() },
              onOpenChat = { targetChatId ->
                if (MioConstants.SAFE_ID_REGEX.matches(targetChatId)) {
                  navController.navigate(MioRoutes.chatDetail(targetChatId)) {
                    launchSingleTop = true
                  }
                }
              },
              onRetryProfile = { profileReloadTick++ },
              onRetryMoments = { otherProfileViewModel.retryMoments() },
              onDismissActionError = { otherProfileViewModel.clearActionError() },
            )
          }

          composable(MioRoutes.ROUTE_PRIVACY) {
            LegalScreen(
              type = LegalDocumentType.PRIVACY,
              onBack = { navController.popBackStack() },
            )
          }

          composable(MioRoutes.ROUTE_TERMS) {
            LegalScreen(
              type = LegalDocumentType.TERMS,
              onBack = { navController.popBackStack() },
            )
          }

          composable(MioRoutes.ROUTE_EDIT_PROFILE) {
            EditProfileScreen(
              profile = myProfile,
              initialBio = settings.bio,
              profilePhotoPath = settings.profilePhotoPath,
              profileBannerPath = settings.profileBannerPath,
              isSubmitting = profileSubmitting,
              actionError = profileError,
              onBack = {
                profileViewModel.clearError()
                navController.popBackStack()
              },
              onOpenCategoryPicker = {
                profileViewModel.clearError()
                navController.navigate(MioRoutes.ROUTE_CATEGORY_PICKER) { launchSingleTop = true }
              },
              onUploadProfilePhoto = { preparedUpload ->
                publicProfileRepo.uploadProfilePhotoFile(
                  uid = currentUserId,
                  file = preparedUpload.file,
                  fileName = preparedUpload.uploadFileName,
                  mimeType = preparedUpload.mimeType,
                )
              },
              onUploadProfileBanner = { preparedUpload ->
                publicProfileRepo.uploadProfileBannerFile(
                  uid = currentUserId,
                  file = preparedUpload.file,
                  fileName = preparedUpload.uploadFileName,
                  mimeType = preparedUpload.mimeType,
                )
              },
              onSetProfilePhotoPath = { path ->
                scope.launch { preferences.setProfilePhotoPath(path) }
              },
              onSetProfileBannerPath = { path ->
                scope.launch { preferences.setProfileBannerPath(path) }
              },
              onSave = { newName, newBio ->
                profileViewModel.updateProfile(newName, newBio, "") {
                  scope.launch { preferences.setBio(newBio) }
                  navController.popBackStack()
                }
              },
            )
          }

          composable(MioRoutes.ROUTE_CATEGORY_PICKER) {
            CategoryPickerScreen(
              currentCategory = myProfile.category,
              isSubmitting = profileSubmitting,
              actionError = profileError,
              onBack = {
                profileViewModel.clearError()
                navController.popBackStack()
              },
              onSaveCategory = { chosenCategory ->
                profileViewModel.updateCategory(chosenCategory) {
                  navController.popBackStack()
                }
              },
              onClearError = { profileViewModel.clearError() },
            )
          }

          composable(MioRoutes.ROUTE_NOTIFICATIONS) {
            NotificationsScreen(
              notificationsState = notificationsState,
              currentDeviceId = resolvedDeviceId,
              nowMs = notifNowMs,
              busyNotificationIds = busyNotificationIds,
              actionMessage = notifActionMessage,
              actionError = notifActionError,
              onBack = { navController.popBackStack() },
              onMarkSocialRead = { notificationsViewModel?.markSocialAsRead() },
              onLoginAlertOkay = { item, onDone ->
                notificationsViewModel?.respondOkayToLoginAlert(item, onDone)
              },
              onLoginAlertLogoutDevice = { item, onDone ->
                notificationsViewModel?.logoutOtherDevice(item, onDone)
              },
              onOpenStoryLike = { item ->
                if (storyGroups.any { it.ownerUid == myProfile.uid }) {
                  navController.popBackStack()
                  viewingStoryOwnerUid = myProfile.uid
                } else if (item.actorUid.isNotBlank()) {
                  navigateToUserProfile(item.actorUid, item.actorUsername, item.actorDisplayName)
                }
              },
              onOpenStoryComment = { item ->
                if (item.chatId.isNotBlank() && MioConstants.SAFE_ID_REGEX.matches(item.chatId)) {
                  navController.navigate(MioRoutes.chatDetail(item.chatId)) {
                    launchSingleTop = true
                  }
                } else if (item.actorUid.isNotBlank()) {
                  navigateToUserProfile(item.actorUid, item.actorUsername, item.actorDisplayName)
                }
              },
              onRetry = { notificationsViewModel?.retry() },
              onDismissFeedback = { notificationsViewModel?.clearFeedback() },
            )
          }
        }

        androidx.compose.animation.AnimatedVisibility(
          visible = !isConnected,
          enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { -it },
          exit = fadeOut(tween(180)) + slideOutVertically(tween(200)) { -it },
          modifier = Modifier
            .align(Alignment.TopCenter)
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .zIndex(20f),
        ) {
          Surface(
            shape = RoundedCornerShape(24.dp),
            color = MioColors.CardSurface.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, MioColors.DangerEmber.copy(alpha = 0.55f)),
            shadowElevation = 6.dp,
            modifier = Modifier.testTag("offline_status_banner"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Default.CloudOff,
                contentDescription = "Offline",
                tint = MioColors.DangerEmber,
                modifier = Modifier.size(15.dp),
              )
              Text(
                text = "Offline · Showing saved chats",
                style = MaterialTheme.typography.labelMedium,
                color = MioColors.PrimaryText,
              )
            }
          }
        }
      }
    }
    }

  val currentIncomingInvite = incomingInvite
  if (currentActiveCall != null && !isCallMinimized) {
    val resolvedActiveCall = if (currentActiveCall.peerAvatarUrl.isBlank()) {
      currentActiveCall.copy(peerAvatarUrl = partnerAvatarUrls[currentActiveCall.peerUid].orEmpty())
    } else {
      currentActiveCall
    }
    ActiveCallScreen(
      callState = resolvedActiveCall,
      onToggleMic = { callManager.toggleMicMute() },
      onToggleCamera = { callManager.toggleCameraEnabled() },
      onUpgradeToVideo = { callManager.upgradeToVideoCall() },
      onFlipCamera = { callManager.switchCamera() },
      onSelectAudioRoute = { route -> callManager.setAudioRoute(route) },
      onMinimize = { CallSessionHolder.setMinimized(true) },
      onEndCall = { callManager.endCall(CallStatus.ENDED) },
    )
  } else if (currentActiveCall == null && currentIncomingInvite != null) {
    val resolvedInvite = if (currentIncomingInvite.callerAvatarUrl.isBlank()) {
      currentIncomingInvite.copy(callerAvatarUrl = partnerAvatarUrls[currentIncomingInvite.callerId].orEmpty())
    } else {
      currentIncomingInvite
    }
    IncomingCallOverlay(
      invite = resolvedInvite,
      onAccept = {
        answerCallWithPermissions(resolvedInvite)
      },
      onDecline = {
        callManager.declineCall(resolvedInvite, currentUserId)
      },
    )
  }

  val activeCallNotice = callErrorNotice ?: callPermissionNotice
  if (activeCallNotice != null) {
    androidx.compose.material3.AlertDialog(
      onDismissRequest = {
        callManager.clearCallErrorNotice()
        callPermissionNotice = null
      },
      containerColor = MioColors.CardSurface,
      title = {
        Text(
          text = if (activeCallNotice.callType == CallType.VIDEO) {
            MioCopy.CALL_TYPE_VIDEO
          } else {
            MioCopy.CALL_TYPE_VOICE
          },
          color = MioColors.PrimaryText,
        )
      },
      text = {
        Text(
          text = activeCallNotice.message,
          color = MioColors.MutedText,
        )
      },
      confirmButton = {
        androidx.compose.material3.TextButton(
          onClick = {
            callManager.clearCallErrorNotice()
            callPermissionNotice = null
          },
        ) {
          Text("OK", color = MioColors.RoseAccent)
        }
      },
    )
  }

  MomentExpansionOverlay(controller = momentOverlayController)

  val activeStoryGroup = viewingStoryOwnerUid?.let { uid ->
    storyGroups.firstOrNull { it.ownerUid == uid }
  }
  if (activeStoryGroup != null) {
    val canReply = allChatsForSync.any {
      it.partnerUid == activeStoryGroup.ownerUid &&
        it.status == ChatRequestStatus.ACCEPTED &&
        !it.isBlockedAny
    }
    StoryViewerDialog(
      group = activeStoryGroup,
      myUid = currentUserId,
      canReplyInChat = canReply,
      replyStatusNotice = storyViewerNotice,
      allStoryViews = storyViews,
      allStoryViewRecords = storyViewRecords,
      viewerProfiles = storyViewerProfiles,
      onRecordStoryView = { story -> chatListViewModel.recordStoryView(story, myProfile) },
      onObserveActiveStory = { story -> chatListViewModel.observeActiveStory(story) },
      allChats = allChatsForSync,
      myProfile = myProfile,
      onOpenViewerProfile = { targetUid, username, displayName ->
        viewingStoryOwnerUid = null
        navigateToUserProfile(targetUid, username, displayName)
      },
      onDismiss = {
        chatListViewModel.observeActiveStory(null)
        chatListViewModel.clearStoryViewerNotice()
        viewingStoryOwnerUid = null
      },
      onToggleLike = { story -> chatListViewModel.toggleStoryLike(story, myProfile) },
      onDeleteStory = { story -> chatListViewModel.deleteStory(story) },
      onSendReply = { story, replyText ->
        chatListViewModel.replyToStory(story, myProfile, replyText)
      },
      allGroups = storyGroups,
      onSwitchGroup = { nextGroup ->
        chatListViewModel.clearStoryViewerNotice()
        viewingStoryOwnerUid = nextGroup.ownerUid
      },
    )
  }
  }
  }
}


