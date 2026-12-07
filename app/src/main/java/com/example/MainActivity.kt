package com.example

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.Surface
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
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
import com.example.ui.calls.CallsScreen
import com.example.ui.components.LocalMomentOverlayController
import com.example.ui.components.MioDiscreteBottomBar
import com.example.ui.components.MioDiscreteTab
import com.example.ui.components.MioErrorState
import com.example.ui.components.MioLoadingState
import com.example.ui.components.MomentExpansionOverlay
import com.example.ui.components.MomentOverlayController
import com.example.ui.components.OpeningIntroVideo
import com.example.ui.profile.OtherUserProfileScreen
import com.example.ui.profile.OtherUserProfileViewModel
import com.example.ui.settings.LegalDocumentType
import com.example.ui.settings.LegalScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.theme.MioColors
import com.example.ui.theme.MioTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

object MioRoutes {
  const val ROUTE_CHATS = "chats"
  const val ROUTE_SEARCH = "search"
  const val ROUTE_CALLS = "calls"
  const val ROUTE_SETTINGS = "settings"
  const val ROUTE_CHAT_DETAIL = "chat_detail/{chatId}?fromCircle={fromCircle}"
  const val ROUTE_OTHER_PROFILE = "other_profile/{targetUid}?username={username}&displayName={displayName}"
  const val ROUTE_PRIVACY = "privacy"
  const val ROUTE_TERMS = "terms"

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
  val credentialManager = remember(context) { CredentialManager.create(context) }

  val hasCallContext = CallSessionHolder.activeManager?.activeCall?.value != null ||
    pendingOpenActiveCall ||
    pendingIncomingCallAction != null
  var showIntro by rememberSaveable { mutableStateOf(!hasCallContext) }
  LaunchedEffect(hasCallContext) {
    if (hasCallContext) {
      showIntro = false
    }
  }
  var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
  var unauthLegalPage by rememberSaveable { mutableStateOf<LegalDocumentType?>(null) }

  DisposableEffect(Unit) {
    val listener = FirebaseAuth.AuthStateListener { auth ->
      currentUser = auth.currentUser
    }
    Firebase.auth.addAuthStateListener(listener)
    onDispose { Firebase.auth.removeAuthStateListener(listener) }
  }

  LaunchedEffect(Unit) {
    val keepSignedIn = runCatching {
      MioPreferences(context.applicationContext).settings.first().keepSignedIn
    }.getOrDefault(true)
    if (!keepSignedIn) {
      Firebase.auth.signOut()
      currentUser = null
    } else {
      attemptAutoSignIn(
        context = context,
        credentialManager = credentialManager,
        onAuthSuccess = { currentUser = Firebase.auth.currentUser },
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
      val user = currentUser
      if (user == null) {
        val legal = unauthLegalPage
        if (legal != null) {
          BackHandler { unauthLegalPage = null }
          LegalScreen(type = legal, onBack = { unauthLegalPage = null })
        } else {
          AuthScreen(
            onAuthSuccess = { currentUser = Firebase.auth.currentUser },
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
                },
              ) {
                currentUser = null
              }
            },
          )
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
  val presenceService: PresenceService = remember(currentUserId) { RtdbPresenceRepository() }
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
        )
      }
    },
  )

  val profileState by profileViewModel.profileState.collectAsStateWithLifecycle()
  val isSubmitting by profileViewModel.isSubmitting.collectAsStateWithLifecycle()
  val actionError by profileViewModel.actionError.collectAsStateWithLifecycle()

  when (val state = profileState) {
    is UiState.Loading -> MioLoadingState("Signing into Mio...")
    is UiState.Error -> MioErrorState(
      message = state.message,
      onRetry = { reloadTick++ },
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
              val hidePresence = runCatching {
                !MioPreferences(context.applicationContext).settings.first().showOnlineStatus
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
  val scope = rememberCoroutineScope()
  val navController = rememberNavController()
  val navBackStackEntry by navController.currentBackStackEntryAsState()
  val currentRoute = navBackStackEntry?.destination?.route

  var chatListReloadTick by remember { mutableIntStateOf(0) }
  var mipActionError by rememberSaveable { mutableStateOf<String?>(null) }

  val preferences = remember(context) { MioPreferences(context.applicationContext) }
  val settings by preferences.settings.collectAsStateWithLifecycle(initialValue = MioUserSettings())
  val cryptoService: CryptoService = remember(context) { EcdhAesCryptoService(context.applicationContext) }
  val keyFingerprint by produceState(initialValue = "Loading...", key1 = currentUserId) {
    value = runCatching { cryptoService.getKeyFingerprint(currentUserId) }
      .getOrDefault("Pending key setup")
  }

  val localMomentDao = remember(context) {
    MioDatabase.getInstance(context.applicationContext).localMomentDao()
  }
  val chatRepo = remember(currentUserId) {
    val db = FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))
    val dao = MioDatabase.getInstance(context).localMessageDao()
    FirebaseChatRepository(db, cryptoService, dao, settingsStore = preferences)
  }
  val publicProfileRepo = remember(currentUserId) {
    val db = FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))
    FirebasePublicProfileRepository(db)
  }
  val momentsRepo = remember(currentUserId) {
    val db = FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))
    FirebaseMomentsRepository(db)
  }
  val blockedUsers by remember(chatRepo, currentUserId) {
    chatRepo.observeBlockedUsers(currentUserId)
      .catch { emit(emptyList()) }
  }.collectAsStateWithLifecycle(initialValue = emptyList())
  val localMoments by localMomentDao.observeMoments(currentUserId).collectAsStateWithLifecycle(initialValue = emptyList())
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
          chatService = FirebaseChatRepository(db, crypto, dao, settingsStore = prefs),
          presenceService = presenceService,
          preferences = prefs,
          currentUserId = currentUserId,
          storiesService = FirebaseStoriesRepository(db, StoryCleanupHelper(db)),
        )
      }
    },
  )

  val chatsState by chatListViewModel.chatsState.collectAsStateWithLifecycle()
  val storyGroups by chatListViewModel.storyGroups.collectAsStateWithLifecycle()
  val storyUploadStage by chatListViewModel.storyUploadStage.collectAsStateWithLifecycle()
  val storyViewerNotice by chatListViewModel.storyViewerNotice.collectAsStateWithLifecycle()
  val searchResult by chatListViewModel.searchResult.collectAsStateWithLifecycle()
  val searchError by chatListViewModel.searchError.collectAsStateWithLifecycle()
  val isSearching by chatListViewModel.isSearching.collectAsStateWithLifecycle()
  val actionMessage by chatListViewModel.actionMessage.collectAsStateWithLifecycle()
  val profileSubmitting by profileViewModel.isSubmitting.collectAsStateWithLifecycle()
  val profileError by profileViewModel.actionError.collectAsStateWithLifecycle()

  LaunchedEffect(currentUserId) {
    preferences.setSaveToGalleryDefault(myProfile.saveToGalleryDefault)
  }

  val allChatsForSync = (chatsState as? UiState.Success)?.data.orEmpty()
  val activeMipPartnerForSync = allChatsForSync.firstOrNull { it.isMipActive }?.partnerDisplayName
  val connectionsCountForSync = allChatsForSync.count {
    it.status == ChatRequestStatus.ACCEPTED && !it.isBlockedAny
  }
  LaunchedEffect(myProfile, connectionsCountForSync, activeMipPartnerForSync) {
    publicProfileRepo.syncOwnPublicProfile(
      profile = myProfile,
      connectionsCount = connectionsCountForSync,
      activeMipPartnerName = activeMipPartnerForSync,
    )
  }

  val navigateToUserProfile: (String, String, String) -> Unit = { targetUid, username, displayName ->
    if (targetUid == currentUserId) {
      navController.navigate(MioRoutes.ROUTE_SETTINGS) {
        popUpTo(MioRoutes.ROUTE_CHATS) { saveState = true }
        launchSingleTop = true
        restoreState = true
      }
    } else if (MioConstants.SAFE_ID_REGEX.matches(targetUid)) {
      navController.navigate(MioRoutes.otherProfile(targetUid, username, displayName)) {
        launchSingleTop = true
      }
    }
  }

  var pendingOutgoingCall by remember { mutableStateOf<Pair<ChatThreadPreview, Boolean>?>(null) }
  var pendingIncomingAccept by remember { mutableStateOf<IncomingCallInvite?>(null) }
  var callPermissionNotice by remember { mutableStateOf<String?>(null) }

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
        )
      } else {
        callPermissionNotice = MioCopy.CALL_PERMISSION_REQUIRED
      }
    } else if (pendingIn != null) {
      val isVideo = pendingIn.type == CallType.VIDEO
      val cameraGranted = !isVideo || grants[Manifest.permission.CAMERA] == true ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
      if (audioGranted && cameraGranted) {
        callManager.answerCall(pendingIn, currentUserId)
      } else {
        callPermissionNotice = MioCopy.CALL_PERMISSION_REQUIRED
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
      callManager.answerCall(invite, currentUserId)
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

  LaunchedEffect(currentUserId, settings.pendingFcmToken, myProfile.fcmToken) {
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
  val persistedShowOnlineStatus by remember(preferences) {
    preferences.settings.map { it.showOnlineStatus }
  }.collectAsStateWithLifecycle(initialValue = null)

  LaunchedEffect(currentUserId, persistedShowOnlineStatus) {
    val enabled = persistedShowOnlineStatus ?: return@LaunchedEffect
    presenceService.bindPresence(currentUserId, enabled)
  }

  DisposableEffect(lifecycleOwner, currentUserId, persistedShowOnlineStatus) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_START -> {
          ActiveChatTracker.setAppForegrounded(true)
          callManager.onAppForegrounded()
          val enabled = persistedShowOnlineStatus
          if (enabled != null) {
            presenceService.bindPresence(currentUserId, enabled)
          }
        }
        Lifecycle.Event.ON_STOP -> {
          val rotating = (context as? ComponentActivity)?.isChangingConfigurations == true
          if (!rotating) {
            ActiveChatTracker.setAppForegrounded(false)
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            val isScreenInteractive = pm?.isInteractive ?: true
            callManager.onAppBackgrounded(isScreenInteractive = isScreenInteractive)
            val enabled = persistedShowOnlineStatus
            if (enabled != null) {
              CoroutineScope(Dispatchers.IO + NonCancellable).launch {
                presenceService.goOfflineAndClear(
                  myUid = currentUserId,
                  removeNode = !enabled,
                )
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

  val showChrome = currentRoute in setOf(
    MioRoutes.ROUTE_CHATS,
    MioRoutes.ROUTE_SEARCH,
    MioRoutes.ROUTE_CALLS,
    MioRoutes.ROUTE_SETTINGS,
    MioRoutes.ROUTE_OTHER_PROFILE,
  )

  val currentActiveCall = activeCall
  val showMinimizedBanner = currentActiveCall != null && isCallMinimized
  val momentOverlayController = remember { MomentOverlayController() }
  LaunchedEffect(currentRoute) {
    if (currentRoute != MioRoutes.ROUTE_SETTINGS && currentRoute != MioRoutes.ROUTE_OTHER_PROFILE) {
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
          currentRoute = currentRoute,
          chatBadgeCount = chatBadgeCount,
          backdropLayer = screenBackdropLayer,
          backdropOriginInRoot = backdropOriginInRoot,
          onTabSelected = { tab ->
            when (tab) {
              MioDiscreteTab.CHAT -> {
                navController.navigate(MioRoutes.ROUTE_CHATS) {
                  popUpTo(MioRoutes.ROUTE_CHATS) { saveState = true }
                  launchSingleTop = true
                  restoreState = true
                }
              }
              MioDiscreteTab.SEARCH -> {
                navController.navigate(MioRoutes.ROUTE_SEARCH) {
                  popUpTo(MioRoutes.ROUTE_CHATS) { saveState = true }
                  launchSingleTop = true
                  restoreState = true
                }
              }
              MioDiscreteTab.CALLS -> {
                navController.navigate(MioRoutes.ROUTE_CALLS) {
                  popUpTo(MioRoutes.ROUTE_CHATS) { saveState = true }
                  launchSingleTop = true
                  restoreState = true
                }
              }
              MioDiscreteTab.PROFILE -> {
                navController.navigate(MioRoutes.ROUTE_SETTINGS) {
                  popUpTo(MioRoutes.ROUTE_CHATS) { saveState = true }
                  launchSingleTop = true
                  restoreState = true
                }
              }
            }
          },
        )
      }
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .onGloballyPositioned { coords ->
          backdropOriginInRoot = coords.positionInRoot()
        }
        .drawWithContent {
          screenBackdropLayer.record {
            this@drawWithContent.drawContent()
          }
          drawLayer(screenBackdropLayer)
        },
    ) {
    NavHost(
      navController = navController,
      startDestination = MioRoutes.ROUTE_CHATS,
      modifier = Modifier.fillMaxSize(),
    ) {
      composable(MioRoutes.ROUTE_CHATS) {
        ChatListScreen(
          myProfile = myProfile,
          chatsState = chatsState,
          storyGroups = storyGroups,
          storyUploadStage = storyUploadStage,
          storyViewerNotice = storyViewerNotice,
          saveToGalleryDefault = settings.saveToGalleryDefault,
          searchResult = searchResult,
          searchError = searchError,
          isSearching = isSearching,
          actionMessage = actionMessage,
          chatWallpaperPath = settings.chatWallpaperPath,
          contentPadding = innerPadding,
          initialOpenConnectDialog = openConnectDialogState,
          onConnectDialogDismissed = { openConnectDialogState = false },
          onOpenChat = { chatId, fromCircle ->
            MioNotificationHelper.cancelMessageNotification(context, chatId)
            navController.navigate(MioRoutes.chatDetail(chatId, fromCircle))
          },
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
          onInvalidStoryFormat = { msg -> chatListViewModel.showActionMessage(msg) },
          onToggleStoryLike = { story -> chatListViewModel.toggleStoryLike(story) },
          onDeleteStory = { story -> chatListViewModel.deleteStory(story) },
          onSendStoryReply = { story, replyText ->
            chatListViewModel.replyToStory(story, myProfile, replyText)
          },
          onClearStoryViewerNotice = { chatListViewModel.clearStoryViewerNotice() },
          onRefreshStories = { chatListViewModel.refreshStories() },
          onRetry = { chatListReloadTick++ },
          onDismissActionMessage = { chatListViewModel.clearActionMessage() },
        )
      }

      composable(MioRoutes.ROUTE_SEARCH) {
        val existingChats = (chatsState as? UiState.Success)?.data ?: emptyList()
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
          onOpenChat = { chatId -> navController.navigate(MioRoutes.chatDetail(chatId)) },
          onOpenUserProfile = navigateToUserProfile,
          existingChats = existingChats,
        )
      }

      composable(MioRoutes.ROUTE_CALLS) {
        CallsScreen(contentPadding = innerPadding)
      }

      composable(MioRoutes.ROUTE_SETTINGS) {
        val allChats = (chatsState as? UiState.Success)?.data.orEmpty()
        val activeMipChat = allChats.firstOrNull { it.isMipActive }
        val connectionsCount = allChats.count {
          it.status == ChatRequestStatus.ACCEPTED && !it.isBlockedAny
        }
        var profileUploadError by rememberSaveable { mutableStateOf<String?>(null) }
        SettingsScreen(
          profile = myProfile,
          keyFingerprint = keyFingerprint,
          settings = settings,
          blockedUsers = blockedUsers,
          activeMipPartnerName = activeMipChat?.partnerDisplayName,
          connectionsCount = connectionsCount,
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
            if (activeMipChat != null) {
              scope.launch {
                val db = FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))
                val mipRepo = FirebaseMipRepository(db, cryptoService)
                mipRepo.unlinkMip(activeMipChat.chatId, myProfile)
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
            scope.launch { preferences.setShowOnlineStatus(enabled) }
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
          onSetLastActiveEnabled = { enabled ->
            scope.launch { preferences.setLastActiveEnabled(enabled) }
          },
          onSetActiveNowEnabled = { enabled ->
            scope.launch { preferences.setActiveNowEnabled(enabled) }
          },
          onSetReadReceiptsEnabled = { enabled ->
            scope.launch { preferences.setReadReceiptsEnabled(enabled) }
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
        )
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
                    chatService = FirebaseChatRepository(db, crypto, dao, settingsStore = prefs),
                    presenceService = presenceService,
                    mipService = FirebaseMipRepository(db, crypto),
                    moodFeedbackManager = MoodFeedbackManager(app),
                    preferences = prefs,
                    chatId = chatId,
                    currentUserId = currentUserId,
                  )
                }
              },
            )

            val chatState by detailViewModel.chatState.collectAsStateWithLifecycle()
            val messagesState by detailViewModel.messagesState.collectAsStateWithLifecycle()
            val replyQuote by detailViewModel.replyQuote.collectAsStateWithLifecycle()
            val selectedMood by detailViewModel.selectedMood.collectAsStateWithLifecycle()
            val bannerNotice by detailViewModel.bannerNotice.collectAsStateWithLifecycle()

            ChatDetailScreen(
              myProfile = myProfile,
              chatState = chatState,
              messagesState = messagesState,
              replyQuote = replyQuote,
              selectedMood = selectedMood,
              bannerNotice = bannerNotice,
              useWallpaperMode = fromCircle,
              chatWallpaperPath = settings.chatWallpaperPath,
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
              onSelectMood = { mood -> detailViewModel.selectMood(mood) },
              onToggleReaction = { msgId, emoji -> detailViewModel.toggleReaction(msgId, emoji) },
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
        }
      }
      }
    }

  val currentIncomingInvite = incomingInvite
  if (currentActiveCall != null && !isCallMinimized) {
    ActiveCallScreen(
      callState = currentActiveCall,
      onToggleMic = { callManager.toggleMicMute() },
      onToggleCamera = { callManager.toggleCameraEnabled() },
      onFlipCamera = { callManager.switchCamera() },
      onSelectAudioRoute = { route -> callManager.setAudioRoute(route) },
      onMinimize = { CallSessionHolder.setMinimized(true) },
      onEndCall = { callManager.endCall(CallStatus.ENDED) },
    )
  } else if (currentActiveCall == null && currentIncomingInvite != null) {
    IncomingCallOverlay(
      invite = currentIncomingInvite,
      onAccept = {
        answerCallWithPermissions(currentIncomingInvite)
      },
      onDecline = {
        callManager.declineCall(currentIncomingInvite, currentUserId)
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
          text = MioCopy.CALL_TYPE_VOICE,
          color = MioColors.PrimaryText,
        )
      },
      text = {
        Text(
          text = activeCallNotice,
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
  }
  }
}


