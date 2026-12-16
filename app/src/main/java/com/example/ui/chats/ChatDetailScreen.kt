package com.example.ui.chats

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import java.io.File
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.delete
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AccountBox
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Mood
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import com.example.R
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.mio.app.ui.voice.MioVoiceWaveOverlay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.core.config.CatMood
import com.example.core.config.FeatureFlags
import com.example.core.config.MioConstants
import com.example.core.config.MioCopy
import com.example.data.model.ChatMessage
import com.example.data.model.ChatRequestStatus
import com.example.data.model.ChatThreadPreview
import com.example.data.model.MessageContent
import com.example.data.model.MessageStatus
import com.example.data.model.MipStatus
import com.example.data.model.ReplyQuote
import com.example.data.model.ReportReason
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.ui.components.MioEmptyState
import com.example.ui.components.MioErrorState
import com.example.ui.components.MioLoadingState
import com.example.ui.components.MoodCatArtwork
import com.example.ui.components.SealedLetterRevealDialog
import com.example.ui.components.WaxSealEmblem
import com.example.ui.theme.MioColors
import com.example.ui.theme.MioGradients
import com.example.ui.theme.MioMotion
import com.example.ui.theme.MioRadii
import com.example.ui.theme.MioSpacing
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatDetailScreen(
  myProfile: UserProfile,
  chatState: UiState<ChatThreadPreview?>,
  messagesState: UiState<List<ChatMessage>>,
  replyQuote: ReplyQuote?,
  selectedMood: CatMood?,
  bannerNotice: String?,
  readReceiptsEnabled: Boolean = true,
  useWallpaperMode: Boolean = false,
  chatWallpaperPath: String? = null,
  partnerAvatarUrl: String = "",
  partnerHasUnviewedStory: Boolean = false,
  onBack: () -> Unit,
  onTextChanged: (String) -> Unit,
  onClearTyping: () -> Unit = {},
  onSendMessage: (ChatThreadPreview, String) -> Boolean,
  onRetryFailedMessage: (ChatThreadPreview, String) -> Unit,
  onSetReplyQuote: (ChatMessage, String) -> Unit,
  onClearReplyQuote: () -> Unit,
  onSelectMood: (CatMood?) -> Unit,
  onToggleReaction: (String, String) -> Unit,
  onDeleteForMe: (String) -> Unit,
  onDeleteForEveryone: (String) -> Unit,
  onClearChat: (ChatThreadPreview) -> Unit,
  onRespondToChatInvite: (Boolean) -> Unit,
  onBlockPartner: (ChatThreadPreview) -> Unit,
  onUnblockPartner: (ChatThreadPreview) -> Unit,
  onReportPartner: (ChatThreadPreview, ReportReason, String?) -> Unit,
  onSendMipLetter: (ChatThreadPreview, String, () -> Unit) -> Unit,
  onRespondToMip: (ChatThreadPreview, Boolean) -> Unit,
  onStartAudioCall: (ChatThreadPreview) -> Unit = {},
  onStartVideoCall: (ChatThreadPreview) -> Unit = {},
  onOpenUserProfile: (uid: String, username: String, displayName: String) -> Unit = { _, _, _ -> },
  onDismissBanner: () -> Unit,
  onRetry: () -> Unit,
  onSendVoiceNote: (ChatThreadPreview, File) -> Unit = { _, _ -> },
  voiceRecorderFactory: ((android.content.Context, () -> Unit) -> com.example.core.media.VoiceNoteRecorder)? = null,
) {
  val clipboard = LocalClipboardManager.current
  val density = LocalDensity.current
  val scope = rememberCoroutineScope()
  val listState = rememberLazyListState()

  val composerState = rememberTextFieldState()
  val flightController = remember { WaterDropFlightController() }
  var composerPillRectInRoot by remember { mutableStateOf(Rect.Zero) }
  var composerTextOffsetXPx by remember { mutableFloatStateOf(0f) }
  var listViewportRectInRoot by remember { mutableStateOf(Rect.Zero) }
  val composerRecoilScale = remember { Animatable(1f) }
  val composerRecoilAlpha = remember { Animatable(1f) }

  var showMoodPicker by rememberSaveable { mutableStateOf(false) }
  var showOverflowMenu by remember { mutableStateOf(false) }
  var selectedMessageIdForSheet by rememberSaveable { mutableStateOf<String?>(null) }
  var showCustomEmojiDialogForMessageId by rememberSaveable { mutableStateOf<String?>(null) }
  var showReportDialog by rememberSaveable { mutableStateOf(false) }
  var showClearChatDialog by rememberSaveable { mutableStateOf(false) }
  var reportExcerpt by rememberSaveable { mutableStateOf("") }
  var showComposeMipDialog by rememberSaveable { mutableStateOf(false) }
  var showSealRevealDialog by rememberSaveable { mutableStateOf(false) }
  var isVoiceMode by rememberSaveable { mutableStateOf(false) }
  var isVoiceRecording by remember { mutableStateOf(false) }
  var voiceLevel by remember { mutableFloatStateOf(0f) }
  var voiceSendTrigger by remember { mutableIntStateOf(0) }
  var voiceNotice by remember { mutableStateOf<String?>(null) }

  var voicePlaybackState by remember { mutableStateOf(com.example.core.media.VoicePlaybackState()) }
  val voicePlayer = remember {
    com.example.core.media.VoiceNotePlayerController { state ->
      voicePlaybackState = state
    }
  }

  LaunchedEffect(voicePlaybackState.isPlaying) {
    while (voicePlaybackState.isPlaying) {
      voicePlayer.syncProgress()
      kotlinx.coroutines.delay(150L)
    }
  }

  val wallpaperBitmap = com.example.ui.components.rememberSampledLocalBitmap(
    filePath = chatWallpaperPath,
    maxEdgePx = 1600,
  )

  val chat = (chatState as? UiState.Success)?.data
  val lifecycleOwner = LocalLifecycleOwner.current

  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_STOP) {
        onClearTyping()
        voicePlayer.stopAndRelease()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      voicePlayer.stopAndRelease()
    }
  }

  val messages = (messagesState as? UiState.Success)?.data ?: emptyList()
  val reversedMessages = remember(messages) { messages.asReversed() }
  val isMessagesSuccess = messagesState is UiState.Success
  val messageIds = remember(reversedMessages) { reversedMessages.map { it.id } }
  val selectedMessageForSheet = selectedMessageIdForSheet?.let { id ->
    messages.firstOrNull { it.id == id }
  }

  val atBottomThresholdPx = with(density) { MioSpacing.chatAtBottomThreshold.toPx().roundToInt() }
  val isAtBottom by remember(listState, atBottomThresholdPx, messages.size) {
    derivedStateOf {
      messages.isEmpty() ||
        (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset <= atBottomThresholdPx)
    }
  }

  var knownMessageIds by remember(chat?.chatId) { mutableStateOf<Set<String>?>(null) }
  var wasAtBottomBeforeUpdate by remember(chat?.chatId) { mutableStateOf(true) }
  var autoScrollingToBottom by remember(chat?.chatId) { mutableStateOf(false) }
  var pendingScrollFromSend by remember(chat?.chatId) { mutableStateOf(false) }
  var unreadBelow by rememberSaveable(chat?.chatId) { mutableIntStateOf(0) }

  fun scrollToNewestMessage(immediate: Boolean = false) {
    unreadBelow = 0
    autoScrollingToBottom = true
    wasAtBottomBeforeUpdate = true
    scope.launch {
      try {
        if (immediate) {
          listState.scrollToItem(0)
        } else {
          listState.animateScrollToItem(0)
        }
      } finally {
        autoScrollingToBottom = false
        wasAtBottomBeforeUpdate = isAtBottom
      }
    }
  }

  LaunchedEffect(isAtBottom, autoScrollingToBottom) {
    if (!autoScrollingToBottom) {
      wasAtBottomBeforeUpdate = isAtBottom
    }
    if (isAtBottom) {
      unreadBelow = 0
    }
  }

  LaunchedEffect(messages) {
    flightController.onMessagesUpdated(messages, myProfile.uid)
  }

  LaunchedEffect(chat?.chatId, isMessagesSuccess, messageIds) {
    if (!isMessagesSuccess) return@LaunchedEffect
    val previousKnown = knownMessageIds
    if (previousKnown == null) {
      knownMessageIds = messageIds.toSet()
      unreadBelow = 0
      return@LaunchedEffect
    }
    if (messageIds.isEmpty()) {
      knownMessageIds = emptySet()
      unreadBelow = 0
      pendingScrollFromSend = false
      return@LaunchedEffect
    }
    val addedIds = messageIds.filter { it !in previousKnown }
    knownMessageIds = messageIds.toSet()
    if (addedIds.isEmpty()) return@LaunchedEffect

    val addedMessages = reversedMessages.filter { it.id in addedIds }
    val hasMyOutgoing = addedMessages.any { it.senderUid == myProfile.uid }
    if (pendingScrollFromSend || hasMyOutgoing) {
      pendingScrollFromSend = false
      scrollToNewestMessage(immediate = flightController.activeFlights.isNotEmpty())
    } else if (wasAtBottomBeforeUpdate) {
      scrollToNewestMessage(immediate = false)
    } else {
      unreadBelow += addedMessages.size
    }
  }

  val activeChat = chat?.takeIf { it.status == ChatRequestStatus.ACCEPTED && !it.isBlockedAny }
  val inVoiceMode = FeatureFlags.VOICE_NOTES && isVoiceMode && activeChat != null
  val navBarBottomPadding = WindowInsets.navigationBars.exclude(WindowInsets.ime).asPaddingValues().calculateBottomPadding()
  val chatBackdropLayer = rememberGraphicsLayer()
  var chatBackdropOriginInRoot by remember { mutableStateOf(Offset.Zero) }

  // Root Box with Pure Black (#000000) and whole-screen imePadding
  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(MioColors.PureBlack)
      .imePadding(),
  ) {
    MioVoiceWaveOverlay(
      isRecording = isVoiceRecording,
      sendTrigger = voiceSendTrigger,
      voiceLevel = voiceLevel,
      statusBottomPadding = 136.dp,
      modifier = Modifier
        .fillMaxSize()
        .then(
          if (inVoiceMode) {
            Modifier
              .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                  chatBackdropOriginInRoot = coords.positionInRoot()
                }
              }
              .drawWithContent {
                if (size.width >= 1f && size.height >= 1f) {
                  chatBackdropLayer.record {
                    this@drawWithContent.drawContent()
                  }
                  if (chatBackdropLayer.size.width > 0 && chatBackdropLayer.size.height > 0) {
                    drawLayer(chatBackdropLayer)
                  } else {
                    drawContent()
                  }
                } else {
                  drawContent()
                }
              }
          } else {
            Modifier
          }
        ),
    ) {
      Column(
        modifier = Modifier
          .fillMaxSize()
          .background(MioColors.PureBlack),
      ) {
        // 1. Wallpaper card (custom photo or bluish gradient when opened from circle, pure black when opened from list)
        Box(
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .then(
              if (useWallpaperMode && !inVoiceMode) {
                Modifier.clip(
                  RoundedCornerShape(
                    bottomStart = MioRadii.wallpaperCardBottom,
                    bottomEnd = MioRadii.wallpaperCardBottom,
                  )
                )
              } else {
                Modifier.clip(RectangleShape)
              }
            )
            .background(MioColors.PureBlack),
        ) {
          if (useWallpaperMode) {
          if (wallpaperBitmap != null) {
            // Base background gradient matching image palette so any gaps look cohesive
            Box(
              modifier = Modifier
                .fillMaxSize()
                .background(
                  Brush.verticalGradient(
                    listOf(
                      MioColors.ChatWallpaperTop,
                      MioColors.ChatWallpaperUpperMid,
                      MioColors.ChatWallpaperMid,
                      MioColors.ChatWallpaperLowerMid,
                      MioColors.ChatWallpaperBottom,
                    )
                  )
                )
            )

            // Blurred backdrop layer for soft ambient extension if image is short
            androidx.compose.foundation.Image(
              bitmap = wallpaperBitmap.asImageBitmap(),
              contentDescription = null,
              contentScale = ContentScale.Crop,
              modifier = Modifier
                .fillMaxSize()
                .alpha(0.5f)
                .then(
                  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Modifier.blur(28.dp)
                  } else {
                    Modifier
                  }
                ),
            )

            // Main crisp wallpaper image
            androidx.compose.foundation.Image(
              bitmap = wallpaperBitmap.asImageBitmap(),
              contentDescription = null,
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize(),
            )

            // Upper blur / soft vignette: fades top into soft dark/translucent so header & status bar are crystal clear
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .align(Alignment.TopCenter)
                .background(
                  Brush.verticalGradient(
                    colors = listOf(
                      MioColors.PureBlack.copy(alpha = 0.70f),
                      MioColors.PureBlack.copy(alpha = 0.35f),
                      Color.Transparent,
                    )
                  )
                )
            )

            // Lower blur / soft vignette: fades bottom into pure black so if image is shorter it dissolves into pure black
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
                .align(Alignment.BottomCenter)
                .background(
                  Brush.verticalGradient(
                    colors = listOf(
                      Color.Transparent,
                      MioColors.PureBlack.copy(alpha = 0.35f),
                      MioColors.PureBlack.copy(alpha = 0.75f),
                      MioColors.PureBlack,
                    )
                  )
                )
            )
          } else {
            // Default bluish gradient wallpaper if no custom photo is chosen
            Box(
              modifier = Modifier
                .fillMaxSize()
                .background(
                  Brush.verticalGradient(
                    colors = listOf(
                      MioColors.ChatWallpaperTop,
                      MioColors.ChatWallpaperUpperMid,
                      MioColors.ChatWallpaperMid,
                      MioColors.ChatWallpaperLowerMid,
                      MioColors.ChatWallpaperBottom,
                    ),
                  )
                )
            )

            // Upper soft vignette
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
                .align(Alignment.TopCenter)
                .background(
                  Brush.verticalGradient(
                    colors = listOf(
                      MioColors.PureBlack.copy(alpha = 0.35f),
                      Color.Transparent,
                    )
                  )
                )
            )

            // Lower soft vignette transitioning to pure black
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .height(130.dp)
                .align(Alignment.BottomCenter)
                .background(
                  Brush.verticalGradient(
                    colors = listOf(
                      Color.Transparent,
                      MioColors.PureBlack.copy(alpha = 0.45f),
                      MioColors.PureBlack.copy(alpha = 0.85f),
                    )
                  )
                )
            )
          }
        } else {
          // Pure Black mode (opened from chat list)
          Box(
            modifier = Modifier
              .fillMaxSize()
              .background(MioColors.PureBlack)
          )
        }
        Column(modifier = Modifier.fillMaxSize()) {
          // Replicated Header matching Image 1
          ChatTopHeaderBar(
            chat = chat,
            useWallpaperMode = useWallpaperMode,
            partnerAvatarUrl = partnerAvatarUrl,
            onBack = onBack,
            onStartAudioCall = { chat?.let(onStartAudioCall) },
            onOpenProfileOrActions = {
              if (chat != null && (chat.mipStatus == MipStatus.PENDING || chat.mipStatus == MipStatus.ACCEPTED)) {
                showSealRevealDialog = true
              } else {
                showOverflowMenu = true
              }
            },
            onOpenOverflowMenu = { showOverflowMenu = true },
            showOverflowMenu = showOverflowMenu,
            onDismissOverflowMenu = { showOverflowMenu = false },
            onDeleteChats = { showClearChatDialog = true },
            onToggleBlock = {
              if (chat != null) {
                if (chat.blockedByMe) onUnblockPartner(chat) else onBlockPartner(chat)
              }
            },
            onReport = {
              reportExcerpt = ""
              showReportDialog = true
            },
            onOpenMipCompose = { showComposeMipDialog = true },
            onStartVideoCall = { chat?.let(onStartVideoCall) },
            onOpenPartnerProfile = {
              if (chat != null) {
                onOpenUserProfile(chat.partnerUid, chat.partnerUsername, chat.partnerDisplayName)
              }
            },
          )

          val activeNotice = voiceNotice ?: bannerNotice
          if (activeNotice != null) {
            Surface(
              color = if (useWallpaperMode) MioColors.WallpaperHeaderPill else MioColors.CardSurface,
              border = BorderStroke(1.dp, MioColors.SubtleBorder),
              modifier = Modifier
                .fillMaxWidth()
                .clickable {
                  voiceNotice = null
                  onDismissBanner()
                },
            ) {
              Text(
                text = activeNotice,
                style = MaterialTheme.typography.bodyMedium,
                color = MioColors.PrimaryText,
                modifier = Modifier.padding(horizontal = MioSpacing.md, vertical = MioSpacing.sm),
              )
            }
          }

          when (chatState) {
            is UiState.Loading -> MioLoadingState("Unlocking private room...")
            is UiState.Error -> MioErrorState(chatState.message, onRetry = onRetry)
            is UiState.Success -> {
              if (chat == null) {
                MioEmptyState(
                  title = "Conversation unavailable",
                  body = "This thread may have been removed.",
                  actionLabel = "Go back",
                  onAction = onBack,
                )
              } else {
                if (chat.status == ChatRequestStatus.PENDING) {
                  PendingChatBanner(
                    chat = chat,
                    myUid = myProfile.uid,
                    useWallpaperMode = useWallpaperMode,
                    onAccept = { onRespondToChatInvite(true) },
                    onDecline = { onRespondToChatInvite(false) },
                  )
                } else if (chat.status == ChatRequestStatus.DECLINED) {
                  Surface(
                    color = if (useWallpaperMode) MioColors.WallpaperHeaderPill else MioColors.CardSurface,
                    border = BorderStroke(1.dp, MioColors.SubtleBorder),
                    shape = RoundedCornerShape(MioRadii.md),
                    modifier = Modifier
                      .fillMaxWidth()
                      .padding(MioSpacing.sm),
                  ) {
                    Text(
                      text = "This chat invitation was declined.",
                      style = MaterialTheme.typography.bodyMedium,
                      color = MioColors.MutedText,
                      modifier = Modifier.padding(MioSpacing.md),
                    )
                  }
                } else if (chat.isBlockedAny) {
                  Surface(
                    color = MioColors.DangerEmber.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, MioColors.DangerEmber.copy(alpha = 0.5f)),
                    modifier = Modifier
                      .fillMaxWidth()
                      .padding(MioSpacing.sm),
                    shape = RoundedCornerShape(MioRadii.md),
                  ) {
                    Text(
                      text = MioCopy.BLOCKED_BANNER,
                      style = MaterialTheme.typography.bodyMedium,
                      color = MioColors.DangerEmber,
                      modifier = Modifier.padding(MioSpacing.md),
                    )
                  }
                } else if (chat.mipStatus == MipStatus.PENDING && chat.mipSenderUid != myProfile.uid) {
                  Surface(
                    color = if (useWallpaperMode) MioColors.WallpaperHeaderPill else MioColors.CardSurface,
                    border = BorderStroke(1.dp, MioColors.RoseAccent.copy(alpha = 0.6f)),
                    shape = RoundedCornerShape(MioRadii.md),
                    modifier = Modifier
                      .fillMaxWidth()
                      .padding(horizontal = MioSpacing.md, vertical = MioSpacing.xs)
                      .clickable { showSealRevealDialog = true }
                      .testTag("pending_mip_banner"),
                  ) {
                    Row(
                      modifier = Modifier.padding(MioSpacing.sm),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(MioSpacing.sm),
                    ) {
                      WaxSealEmblem(size = 38.dp)
                      Column(modifier = Modifier.weight(1f)) {
                        Text(
                          text = "${chat.partnerDisplayName} sent you a sealed MIP letter",
                          style = MaterialTheme.typography.titleMedium,
                          color = MioColors.PrimaryText,
                        )
                        Text(
                          text = "Tap to break the wax seal",
                          style = MaterialTheme.typography.labelMedium,
                          color = MioColors.RoseAccent,
                        )
                      }
                    }
                  }
                }

                // Messages LazyColumn inside the wallpaper card
                Box(
                  modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onGloballyPositioned { coords ->
                      if (coords.isAttached) {
                        val pos = coords.positionInRoot()
                        val sz = coords.size
                        listViewportRectInRoot = Rect(
                          left = pos.x,
                          top = pos.y,
                          right = pos.x + sz.width.toFloat(),
                          bottom = pos.y + sz.height.toFloat(),
                        )
                      }
                    },
                ) {
                  when (messagesState) {
                    is UiState.Loading -> MioLoadingState("Decrypting messages...")
                    is UiState.Error -> MioErrorState(messagesState.message, onRetry = onRetry)
                    is UiState.Success -> {
                      if (messages.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize())
                      } else {
                        val lastSentMessageId = remember(reversedMessages, myProfile.uid) {
                          reversedMessages.firstOrNull { it.senderUid == myProfile.uid }?.id
                        }
                        val hiddenIds = flightController.computeHiddenMessageIds(messages, myProfile.uid)
                        LazyColumn(
                          state = listState,
                          reverseLayout = true,
                          modifier = Modifier
                            .fillMaxSize()
                            .testTag("chat_messages_list"),
                          contentPadding = PaddingValues(
                            start = MioSpacing.md,
                            end = MioSpacing.md,
                            top = MioSpacing.sm,
                            bottom = if (inVoiceMode) {
                              MioSpacing.voiceDockClearance + navBarBottomPadding
                            } else {
                              MioSpacing.sm
                            },
                          ),
                          verticalArrangement = Arrangement.spacedBy(MioSpacing.messageItemGap, Alignment.Bottom),
                        ) {
                          itemsIndexed(reversedMessages, key = { _, msg -> msg.id }) { index, message ->
                            val older = reversedMessages.getOrNull(index + 1)
                            val showTimeHeader = older == null ||
                              (message.timestampMs - older.timestampMs) > MioConstants.MESSAGE_TIME_GROUP_GAP_MS
                            val isMine = message.senderUid == myProfile.uid
                            val showStatusLabel = isMine &&
                              (message.id == lastSentMessageId || message.status == MessageStatus.FAILED)

                            Column(modifier = Modifier.fillMaxWidth()) {
                              if (showTimeHeader) {
                                Text(
                                  text = formatMessageDayTime(message.timestampMs),
                                  style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                  color = if (useWallpaperMode) MioColors.BubbleTimestamp else MioColors.MutedText,
                                  textAlign = TextAlign.Center,
                                  modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = MioSpacing.xs),
                                )
                              }

                              SwipeableMessageRow(
                                message = message,
                                isMine = isMine,
                                showStatusLabel = showStatusLabel,
                                readReceiptsEnabled = readReceiptsEnabled,
                                useWallpaperMode = useWallpaperMode,
                                isHiddenForFlight = message.id in hiddenIds,
                                voicePlaybackState = voicePlaybackState,
                                onToggleVoicePlayPause = { filePath, durationMs ->
                                  voicePlayer.togglePlayPause(message.id, filePath, durationMs)
                                },
                                onReportBubbleBounds = { bounds ->
                                  flightController.reportBubbleBounds(message.id, bounds)
                                },
                                onSwipeToReply = {
                                  if (!message.deletedForEveryone) {
                                    onSetReplyQuote(message, chat.partnerDisplayName)
                                  }
                                },
                                onOpenActions = { selectedMessageIdForSheet = message.id },
                                onRetryFailed = { onRetryFailedMessage(chat, message.id) },
                                onReplyQuoteClicked = { quotedId ->
                                  val targetIdx = reversedMessages.indexOfFirst { it.id == quotedId }
                                  if (targetIdx >= 0) {
                                    scope.launch { listState.animateScrollToItem(targetIdx) }
                                  }
                                },
                              )
                            }
                          }
                        }

                        val showScrollToBottomButton = messages.isNotEmpty() && !isAtBottom && !autoScrollingToBottom
                        androidx.compose.animation.AnimatedVisibility(
                          visible = showScrollToBottomButton,
                          enter = fadeIn(tween(MioMotion.fastMs)) + scaleIn(tween(MioMotion.fastMs)),
                          exit = fadeOut(tween(MioMotion.fastMs)) + scaleOut(tween(MioMotion.fastMs)),
                          modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(
                              end = MioSpacing.md,
                              bottom = if (inVoiceMode) {
                                MioSpacing.voiceDockClearance + navBarBottomPadding + MioSpacing.sm
                              } else {
                                MioSpacing.sm
                              },
                            ),
                        ) {
                          ScrollToBottomButton(
                            unreadCount = unreadBelow,
                            useWallpaperMode = useWallpaperMode,
                            onClick = { scrollToNewestMessage(immediate = false) },
                          )
                        }
                      }
                    }
                  }
                }
              }
            }
          }
        }
      }

        // 2. Pure Black (#000000) Bottom Composer Dock (typing mode)
        if (activeChat != null && !inVoiceMode) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .background(MioColors.PureBlack)
              .windowInsetsPadding(WindowInsets.navigationBars.exclude(WindowInsets.ime)),
          ) {
            AnimatedVisibility(
              visible = replyQuote != null,
              enter = fadeIn() + expandVertically(),
              exit = fadeOut() + shrinkVertically(),
            ) {
              replyQuote?.let { quote ->
                ReplyPreviewBar(quote = quote, onClear = onClearReplyQuote)
              }
            }

            AnimatedVisibility(
              visible = showMoodPicker || selectedMood != null,
              enter = fadeIn() + expandVertically(),
              exit = fadeOut() + shrinkVertically(),
            ) {
              MoodCatPickerRow(
                selectedMood = selectedMood,
                onSelectMood = { mood ->
                  onSelectMood(if (selectedMood == mood) null else mood)
                },
              )
            }

            MessageComposerBar(
              textFieldState = composerState,
              selectedMood = selectedMood,
              moodPickerOpen = showMoodPicker,
              pillRecoilScale = composerRecoilScale.value,
              pillRecoilAlpha = composerRecoilAlpha.value,
              onPillBoundsChanged = { pillRect -> composerPillRectInRoot = pillRect },
              onTextAreaOffsetXChanged = { offsetX -> composerTextOffsetXPx = offsetX },
              onTextChanged = { newText ->
                onTextChanged(newText.take(MioConstants.MAX_MESSAGE_LENGTH))
              },
              onToggleMoodPicker = { showMoodPicker = !showMoodPicker },
              onEnterVoiceMode = {
                voiceNotice = null
                isVoiceMode = true
              },
              onSend = {
                voiceNotice = null
                val rawText = composerState.text.toString()
                val capturedMood = selectedMood
                val capturedQuote = replyQuote
                val capturedPillRect = composerPillRectInRoot
                val capturedTextOffsetX = composerTextOffsetXPx
                if (onSendMessage(activeChat, rawText)) {
                  composerState.edit { delete(0, length) }
                  showMoodPicker = false
                  pendingScrollFromSend = true
                  scrollToNewestMessage(immediate = true)
                  if (capturedPillRect.width > 0f && capturedPillRect.height > 0f) {
                    flightController.seedExistingMessages(messages, myProfile.uid)
                    flightController.launchFlight(
                      text = rawText,
                      mood = capturedMood,
                      replyQuote = capturedQuote,
                      sourceRectInRoot = capturedPillRect,
                      sourceTextOffsetXPx = capturedTextOffsetX,
                      listViewportRectInRoot = listViewportRectInRoot,
                      densityScale = density.density,
                    )
                    scope.launch {
                      composerRecoilScale.snapTo(0.965f)
                      composerRecoilAlpha.snapTo(0.35f)
                      launch {
                        composerRecoilScale.animateTo(
                          1f,
                          spring(dampingRatio = 0.72f, stiffness = 480f),
                        )
                      }
                      launch {
                        composerRecoilAlpha.animateTo(1f, tween(220))
                      }
                    }
                  }
                }
              },
            )
          }
        }
      }
    }

    // Floating Voice Mode Dock rendered above MioVoiceWaveOverlay so the wave rises from the bottom edge behind the pill
    if (FeatureFlags.VOICE_NOTES && isVoiceMode && activeChat != null) {
      Column(
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .fillMaxWidth()
          .windowInsetsPadding(WindowInsets.navigationBars.exclude(WindowInsets.ime)),
      ) {
        AnimatedVisibility(
          visible = !isVoiceRecording && replyQuote != null,
          enter = fadeIn() + expandVertically(),
          exit = fadeOut() + shrinkVertically(),
        ) {
          replyQuote?.let { quote ->
            Box(
              modifier = Modifier
                .padding(horizontal = MioSpacing.md, vertical = MioSpacing.xs)
                .clip(RoundedCornerShape(MioRadii.md))
                .background(MioColors.PureBlack.copy(alpha = 0.88f)),
            ) {
              ReplyPreviewBar(quote = quote, onClear = onClearReplyQuote)
            }
          }
        }

        AnimatedVisibility(
          visible = !isVoiceRecording && (showMoodPicker || selectedMood != null),
          enter = fadeIn() + expandVertically(),
          exit = fadeOut() + shrinkVertically(),
        ) {
          Box(
            modifier = Modifier
              .padding(horizontal = MioSpacing.md, vertical = MioSpacing.xs)
              .clip(RoundedCornerShape(MioRadii.md))
              .background(MioColors.PureBlack.copy(alpha = 0.88f)),
          ) {
            MoodCatPickerRow(
              selectedMood = selectedMood,
              onSelectMood = { mood ->
                onSelectMood(if (selectedMood == mood) null else mood)
              },
            )
          }
        }

        VoiceModeBar(
          onTogglePlusOptions = { showMoodPicker = !showMoodPicker },
          onExitVoiceMode = {
            isVoiceRecording = false
            isVoiceMode = false
          },
          onSendVoiceNote = { audioFile ->
            voiceNotice = null
            showMoodPicker = false
            pendingScrollFromSend = true
            scrollToNewestMessage(immediate = true)
            onSendVoiceNote(activeChat, audioFile)
          },
          onErrorNotice = { notice ->
            voiceNotice = notice
          },
          onRecordingStateChanged = { recording ->
            isVoiceRecording = recording
          },
          onVoiceNoteSentSignal = {
            voiceSendTrigger++
          },
          onVoiceLevelChanged = { level ->
            voiceLevel = level
          },
          backdropLayer = chatBackdropLayer,
          backdropOriginInRoot = chatBackdropOriginInRoot,
          voiceRecorderFactory = voiceRecorderFactory,
        )
      }
    }

    WaterDropSendOverlay(
      controller = flightController,
      useWallpaperMode = useWallpaperMode,
    )
  }

  // Long-press / Double-tap Emoji Reaction & Action Sheet
  selectedMessageForSheet?.let { targetMsg ->
    val isMine = targetMsg.senderUid == myProfile.uid
    val canReactAndReply = !targetMsg.deletedForEveryone && targetMsg.status != MessageStatus.FAILED
    ModalBottomSheet(
      onDismissRequest = { selectedMessageIdForSheet = null },
      containerColor = MioColors.CardSurface,
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = MioSpacing.md)
          .padding(bottom = MioSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(MioSpacing.sm),
      ) {
        if (canReactAndReply) {
          Text(
            text = "React with feeling",
            style = MaterialTheme.typography.labelMedium,
            color = MioColors.MutedText,
          )
          LazyRow(
            horizontalArrangement = Arrangement.spacedBy(MioSpacing.sm),
            modifier = Modifier.fillMaxWidth(),
          ) {
            itemsIndexed(MioConstants.QUICK_REACTIONS) { _, emoji ->
              val isSelected = targetMsg.reactions[myProfile.uid] == emoji
              Surface(
                shape = CircleShape,
                color = if (isSelected) MioColors.RoseAccent else MioColors.PureBlack,
                border = BorderStroke(
                  1.dp,
                  if (isSelected) MioColors.RoseAccent else MioColors.SubtleBorder,
                ),
                modifier = Modifier
                  .size(48.dp)
                  .clip(CircleShape)
                  .clickable {
                    onToggleReaction(targetMsg.id, emoji)
                    selectedMessageIdForSheet = null
                  }
                  .testTag("reaction_pick_$emoji"),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Text(text = emoji, style = MaterialTheme.typography.titleLarge)
                }
              }
            }
            item {
              Surface(
                shape = CircleShape,
                color = MioColors.PureBlack,
                border = BorderStroke(1.dp, MioColors.SubtleBorder),
                modifier = Modifier
                  .size(48.dp)
                  .clip(CircleShape)
                  .clickable {
                    selectedMessageIdForSheet = null
                    showCustomEmojiDialogForMessageId = targetMsg.id
                  }
                  .testTag("reaction_pick_custom_plus"),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "Choose custom emoji",
                    tint = MioColors.PrimaryText,
                    modifier = Modifier.size(24.dp),
                  )
                }
              }
            }
          }
        }

        if (canReactAndReply && chat != null) {
          ActionSheetItem(
            icon = Icons.AutoMirrored.Outlined.Reply,
            label = "Reply",
            onClick = {
              onSetReplyQuote(targetMsg, chat.partnerDisplayName)
              selectedMessageIdForSheet = null
            },
          )
          val copyText = when (val c = targetMsg.content) {
            is MessageContent.Text -> c.body
            is MessageContent.Mood -> c.caption
            is MessageContent.Voice -> ""
          }
          if (copyText.isNotBlank()) {
            ActionSheetItem(
              icon = Icons.Outlined.ContentCopy,
              label = "Copy text",
              onClick = {
                clipboard.setText(AnnotatedString(copyText))
                selectedMessageIdForSheet = null
              },
            )
          }
          ActionSheetItem(
            icon = Icons.Outlined.Shield,
            label = "Report with this excerpt",
            tint = MioColors.DangerEmber,
            onClick = {
              reportExcerpt = copyText.take(MioConstants.MAX_REPORT_EXCERPT_LENGTH)
              selectedMessageIdForSheet = null
              showReportDialog = true
            },
          )
        }

        ActionSheetItem(
          icon = Icons.Outlined.DeleteOutline,
          label = "Delete for me",
          tint = MioColors.DangerEmber,
          onClick = {
            onDeleteForMe(targetMsg.id)
            selectedMessageIdForSheet = null
          },
        )

        if (isMine && !targetMsg.deletedForEveryone && targetMsg.status != MessageStatus.FAILED) {
          ActionSheetItem(
            icon = Icons.Outlined.DeleteOutline,
            label = "Delete for everyone",
            tint = MioColors.DangerEmber,
            onClick = {
              onDeleteForEveryone(targetMsg.id)
              selectedMessageIdForSheet = null
            },
          )
        }
      }
    }
  }

  // Custom Emoji Dialog for reacting with OS emoji tray
  showCustomEmojiDialogForMessageId?.let { msgId ->
    var customEmojiText by rememberSaveable { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showCustomEmojiDialogForMessageId = null },
      containerColor = MioColors.CardSurface,
      title = {
        Text("React with custom emoji", color = MioColors.PrimaryText)
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(MioSpacing.sm)) {
          Text(
            text = "Type or pick an emoji from your phone's keyboard emoji tray:",
            color = MioColors.MutedText,
            style = MaterialTheme.typography.bodyMedium,
          )
          OutlinedTextField(
            value = customEmojiText,
            onValueChange = { customEmojiText = it },
            placeholder = { Text("Tap emoji on keyboard", color = MioColors.MutedText) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("custom_emoji_input"),
            colors = OutlinedTextFieldDefaults.colors(
              focusedBorderColor = MioColors.RoseAccent,
              unfocusedBorderColor = MioColors.SubtleBorder,
              focusedTextColor = MioColors.PrimaryText,
              unfocusedTextColor = MioColors.PrimaryText,
            ),
          )
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            val trimmed = customEmojiText.trim()
            if (trimmed.isNotEmpty()) {
              onToggleReaction(msgId, trimmed.take(16))
            }
            showCustomEmojiDialogForMessageId = null
          },
          modifier = Modifier.testTag("custom_emoji_confirm"),
        ) {
          Text("React", color = MioColors.RoseAccent)
        }
      },
      dismissButton = {
        TextButton(
          onClick = { showCustomEmojiDialogForMessageId = null },
          modifier = Modifier.testTag("custom_emoji_cancel"),
        ) {
          Text("Cancel", color = MioColors.MutedText)
        }
      }
    )
  }

  // Compose Sealed MIP Letter Dialog
  if (showComposeMipDialog && chat != null) {
    var mipNote by rememberSaveable { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showComposeMipDialog = false },
      containerColor = MioColors.CardSurface,
      title = {
        Text("Seal a MIP Letter", style = MaterialTheme.typography.headlineMedium, color = MioColors.PrimaryText)
      },
      text = {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(MioSpacing.sm),
        ) {
          WaxSealEmblem(size = 56.dp)
          Text(
            text = "Invite ${chat.partnerDisplayName} to be your Most Important Person.",
            style = MaterialTheme.typography.bodyMedium,
            color = MioColors.MutedText,
          )
          OutlinedTextField(
            value = mipNote,
            onValueChange = { mipNote = it.take(MioConstants.MAX_MIP_NOTE_LENGTH) },
            placeholder = { Text("Write a short private note...") },
            minLines = 3,
            maxLines = 5,
            colors = OutlinedTextFieldDefaults.colors(
              focusedBorderColor = MioColors.RoseAccent,
              unfocusedBorderColor = MioColors.SubtleBorder,
              focusedTextColor = MioColors.PrimaryText,
              unfocusedTextColor = MioColors.PrimaryText,
            ),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("mip_letter_note_input"),
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            onSendMipLetter(chat, mipNote) { showComposeMipDialog = false }
          },
          enabled = mipNote.trim().isNotEmpty(),
          colors = ButtonDefaults.buttonColors(containerColor = MioColors.RoseAccent),
          modifier = Modifier
            .heightIn(min = MioSpacing.minTouchTarget)
            .testTag("send_mip_letter_button"),
        ) {
          Text("Seal & Send", color = MioColors.PureBlack, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(
          onClick = { showComposeMipDialog = false },
          modifier = Modifier.heightIn(min = MioSpacing.minTouchTarget),
        ) {
          Text("Cancel", color = MioColors.MutedText)
        }
      },
    )
  }

  if (showSealRevealDialog && chat != null) {
    val isIncoming = chat.mipSenderUid != myProfile.uid && chat.mipStatus == MipStatus.PENDING
    SealedLetterRevealDialog(
      senderName = if (chat.mipSenderUid == myProfile.uid) myProfile.displayName else chat.partnerDisplayName,
      note = chat.mipNoteDecrypted,
      isIncoming = isIncoming,
      onAccept = {
        onRespondToMip(chat, true)
        showSealRevealDialog = false
      },
      onDecline = {
        onRespondToMip(chat, false)
        showSealRevealDialog = false
      },
      onDismiss = { showSealRevealDialog = false },
    )
  }

  if (showReportDialog && chat != null) {
    var selectedReason by rememberSaveable { mutableStateOf(ReportReason.HARASSMENT) }
    AlertDialog(
      onDismissRequest = { showReportDialog = false },
      containerColor = MioColors.CardSurface,
      title = { Text("Report @${chat.partnerUsername}", color = MioColors.DangerEmber) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(MioSpacing.xs)) {
          ReportReason.entries.forEach { reason ->
            val selected = reason == selectedReason
            Surface(
              shape = RoundedCornerShape(MioRadii.sm),
              color = if (selected) MioColors.PureBlack else MioColors.CardSurface,
              border = BorderStroke(1.dp, if (selected) MioColors.RoseAccent else MioColors.SubtleBorder),
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = MioSpacing.minTouchTarget)
                .clickable { selectedReason = reason },
            ) {
              Text(
                text = reason.label,
                style = MaterialTheme.typography.bodyMedium,
                color = MioColors.PrimaryText,
                modifier = Modifier.padding(MioSpacing.sm),
              )
            }
          }
          OutlinedTextField(
            value = reportExcerpt,
            onValueChange = { reportExcerpt = it.take(MioConstants.MAX_REPORT_EXCERPT_LENGTH) },
            label = { Text("Optional excerpt to share") },
            minLines = 2,
            maxLines = 3,
            colors = OutlinedTextFieldDefaults.colors(
              focusedBorderColor = MioColors.RoseAccent,
              unfocusedBorderColor = MioColors.SubtleBorder,
              focusedTextColor = MioColors.PrimaryText,
              unfocusedTextColor = MioColors.PrimaryText,
            ),
            modifier = Modifier.fillMaxWidth(),
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            onReportPartner(chat, selectedReason, reportExcerpt.ifBlank { null })
            showReportDialog = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = MioColors.DangerEmber),
          modifier = Modifier.heightIn(min = MioSpacing.minTouchTarget),
        ) {
          Icon(
            imageVector = Icons.Outlined.Shield,
            contentDescription = null,
            tint = MioColors.PureBlack,
            modifier = Modifier.size(18.dp),
          )
          Spacer(Modifier.width(MioSpacing.xxs))
          Text("Submit Report", color = MioColors.PureBlack, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(
          onClick = { showReportDialog = false },
          modifier = Modifier.heightIn(min = MioSpacing.minTouchTarget),
        ) {
          Text("Cancel", color = MioColors.MutedText)
        }
      },
    )
  }

  if (showClearChatDialog && chat != null) {
    AlertDialog(
      onDismissRequest = { showClearChatDialog = false },
      containerColor = MioColors.CardSurface,
      title = {
        Text(
          text = MioCopy.DELETE_CHATS_TITLE,
          style = MaterialTheme.typography.titleLarge,
          color = MioColors.PrimaryText,
        )
      },
      text = {
        Text(
          text = MioCopy.DELETE_CHATS_BODY,
          style = MaterialTheme.typography.bodyMedium,
          color = MioColors.MutedText,
        )
      },
      confirmButton = {
        Button(
          onClick = {
            showClearChatDialog = false
            onClearChat(chat)
          },
          colors = ButtonDefaults.buttonColors(containerColor = MioColors.DangerEmber),
          modifier = Modifier
            .heightIn(min = MioSpacing.minTouchTarget)
            .testTag("confirm_delete_chats_button"),
        ) {
          Text(
            text = MioCopy.DELETE_CHATS_CONFIRM,
            color = MioColors.PureBlack,
            fontWeight = FontWeight.Bold,
          )
        }
      },
      dismissButton = {
        TextButton(
          onClick = { showClearChatDialog = false },
          modifier = Modifier.heightIn(min = MioSpacing.minTouchTarget),
        ) {
          Text("Cancel", color = MioColors.MutedText)
        }
      },
    )
  }
}

/**
 * Replicated Top Header Bar matching Image 1:
 * Back arrow, circular avatar, bold 2-line name ("James\nVetrovs"), and two squircle action buttons.
 */
@Composable
private fun ChatTopHeaderBar(
  chat: ChatThreadPreview?,
  useWallpaperMode: Boolean,
  partnerAvatarUrl: String = "",
  partnerHasUnviewedStory: Boolean = false,
  onBack: () -> Unit,
  onStartAudioCall: () -> Unit,
  onOpenProfileOrActions: () -> Unit,
  onOpenOverflowMenu: () -> Unit,
  showOverflowMenu: Boolean,
  onDismissOverflowMenu: () -> Unit,
  onDeleteChats: () -> Unit,
  onToggleBlock: () -> Unit,
  onReport: () -> Unit,
  onOpenMipCompose: () -> Unit,
  onStartVideoCall: () -> Unit,
  onOpenPartnerProfile: () -> Unit = {},
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .statusBarsPadding()
      .heightIn(min = 56.dp)
      .padding(horizontal = 12.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    // 1. Left controls group (Back button + Avatar) with explicit spacing
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      // Back arrow button
      IconButton(
        onClick = onBack,
        modifier = Modifier
          .size(40.dp)
          .testTag("chat_back_button"),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
          contentDescription = "Back",
          tint = Color.White,
          modifier = Modifier.size(22.dp),
        )
      }

      // Circular Avatar (tappable to view partner profile)
      Box(
        modifier = Modifier
          .size(42.dp)
          .clickable(enabled = chat != null, onClick = onOpenPartnerProfile)
          .testTag("chat_header_avatar"),
      ) {
        Box(
          modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(MioColors.PureBlack),
          contentAlignment = Alignment.Center,
        ) {
          if (partnerAvatarUrl.isNotBlank()) {
            var imageLoaded by remember(partnerAvatarUrl) { mutableStateOf(false) }
            if (!imageLoaded) {
              Icon(
                painter = painterResource(id = R.drawable.ic_chat_avatar),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(24.dp),
              )
            }
            AsyncImage(
              model = partnerAvatarUrl,
              contentDescription = chat?.partnerDisplayName ?: "Profile",
              contentScale = ContentScale.Crop,
              onSuccess = { imageLoaded = true },
              onError = { imageLoaded = false },
              modifier = Modifier.fillMaxSize(),
            )
          } else if (chat != null && chat.isMipActive) {
            WaxSealEmblem(size = 32.dp)
          } else {
            Icon(
              painter = painterResource(id = R.drawable.ic_chat_avatar),
              contentDescription = chat?.partnerDisplayName ?: "Profile",
              tint = Color.White,
              modifier = Modifier.size(24.dp),
            )
          }

          if (partnerHasUnviewedStory) {
            Box(
              modifier = Modifier
                .fillMaxSize()
                .padding(top = 6.dp, end = 6.dp),
              contentAlignment = Alignment.TopEnd,
            ) {
              Box(
                modifier = Modifier
                  .size(5.dp)
                  .clip(CircleShape)
                  .background(MioColors.StoryUnseenDarkGreen),
              )
            }
          }
        }
        if (partnerAvatarUrl.isNotBlank() && chat?.isMipActive == true) {
          Box(modifier = Modifier.align(Alignment.BottomEnd)) {
            WaxSealEmblem(size = 15.dp)
          }
        }
      }
    }

    // 2. Center identity block inside a weighted container with explicit horizontal spacing (12.dp)
    // Prevents identity info from ever getting squeezed or crushed by the right action buttons
    Box(
      modifier = Modifier
        .weight(1f)
        .padding(horizontal = 12.dp),
      contentAlignment = Alignment.CenterStart,
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .clickable(enabled = chat != null, onClick = onOpenPartnerProfile)
          .testTag("chat_header_profile_target"),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        if (chat != null) {
          val name = chat.partnerDisplayName.ifBlank { chat.partnerUsername }
          Text(
            text = name,
            style = MaterialTheme.typography.titleLarge.copy(
              fontWeight = FontWeight.Bold,
              fontSize = 17.sp,
              lineHeight = 22.sp,
            ),
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )

          when {
            chat.partnerTyping && chat.status == ChatRequestStatus.ACCEPTED && !chat.isBlockedAny -> {
              Text(
                text = MioCopy.TYPING_INDICATOR,
                style = MaterialTheme.typography.labelMedium.copy(
                  fontSize = 12.sp,
                  lineHeight = 18.sp,
                ),
                color = MioColors.RoseAccent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("chat_header_status"),
              )
            }
            chat.partnerOnline && chat.status == ChatRequestStatus.ACCEPTED && !chat.isBlockedAny -> {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.testTag("chat_header_status"),
              ) {
                Box(
                  modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(MioColors.OnlineGreen),
                )
                Text(
                  text = MioCopy.ACTIVE_NOW_LABEL,
                  style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                  ),
                  color = if (useWallpaperMode) MioColors.HeaderSubtitleMuted else Color(0xFFA8ADB8),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
            chat.partnerLastActiveMs > 0L && chat.status == ChatRequestStatus.ACCEPTED && !chat.isBlockedAny -> {
              Text(
                text = formatLastActive(chat.partnerLastActiveMs),
                style = MaterialTheme.typography.labelMedium.copy(
                  fontSize = 12.sp,
                  lineHeight = 18.sp,
                ),
                color = if (useWallpaperMode) MioColors.HeaderSubtitleMuted else Color(0xFFA8ADB8),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("chat_header_status"),
              )
            }
            chat.isBlockedAny -> {
              Text(
                text = "Blocked",
                style = MaterialTheme.typography.labelMedium.copy(
                  fontSize = 12.sp,
                  lineHeight = 18.sp,
                ),
                color = MioColors.DangerEmber,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("chat_header_status"),
              )
            }
            chat.partnerUsername.isNotBlank() -> {
              Text(
                text = "@${chat.partnerUsername.removePrefix("@")}",
                style = MaterialTheme.typography.labelMedium.copy(
                  fontSize = 12.sp,
                  lineHeight = 18.sp,
                ),
                color = if (useWallpaperMode) MioColors.HeaderSubtitleMuted else Color(0xFFA8ADB8),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("chat_header_status"),
              )
            }
            else -> Unit
          }
        } else {
          Text(
            text = "Conversation",
            style = MaterialTheme.typography.titleLarge.copy(
              fontWeight = FontWeight.Bold,
              fontSize = 17.sp,
              lineHeight = 22.sp,
            ),
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }

    // 3. Right Action Buttons (Borderless Call, Video Call, and Profile/Actions)
    if (chat != null && chat.status == ChatRequestStatus.ACCEPTED && !chat.isBlockedAny) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        // 1. Borderless Voice Call Icon Button (#2DC653)
        IconButton(
          onClick = onStartAudioCall,
          modifier = Modifier
            .size(44.dp)
            .testTag("chat_voice_call_button"),
        ) {
          Icon(
            imageVector = Icons.Filled.Call,
            contentDescription = MioCopy.CALL_TYPE_VOICE,
            tint = MioColors.CallIconGreen,
            modifier = Modifier.size(22.dp),
          )
        }

        // 2. Borderless Video Call Icon Button (#CAF0F8)
        if (FeatureFlags.AUDIO_VIDEO_CALLS) {
          IconButton(
            onClick = onStartVideoCall,
            modifier = Modifier
              .size(44.dp)
              .testTag("chat_video_call_button"),
          ) {
            Icon(
              imageVector = Icons.Filled.Videocam,
              contentDescription = MioCopy.CALL_TYPE_VIDEO,
              tint = MioColors.VideoCallIconIce,
              modifier = Modifier.size(24.dp),
            )
          }
        }

        // 3. Profile / Action Button squircle
        Box {
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = if (useWallpaperMode) MioColors.WallpaperHeaderPill else MioColors.PureBlackHeaderPill,
            border = BorderStroke(1.dp, if (useWallpaperMode) Color(0x33FFFFFF) else MioColors.SubtleBorder),
            modifier = Modifier
              .size(42.dp)
              .clip(RoundedCornerShape(14.dp))
              .clickable(onClick = onOpenProfileOrActions)
              .testTag("chat_overflow_button"),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector = Icons.Outlined.AccountBox,
                contentDescription = "Contact details and options",
                tint = Color.White,
                modifier = Modifier.size(20.dp),
              )
            }
          }

          DropdownMenu(
            expanded = showOverflowMenu,
            onDismissRequest = onDismissOverflowMenu,
            containerColor = MioColors.CardSurface,
          ) {
            if (FeatureFlags.AUDIO_VIDEO_CALLS) {
              DropdownMenuItem(
                text = { Text(MioCopy.CALL_TYPE_VIDEO, color = MioColors.PrimaryText) },
                leadingIcon = {
                  Icon(Icons.Filled.Videocam, contentDescription = null, tint = MioColors.VideoCallIconIce)
                },
                onClick = {
                  onDismissOverflowMenu()
                  onStartVideoCall()
                },
              )
            }
            DropdownMenuItem(
              text = {
                Text(
                  if (chat.isMipActive || chat.mipStatus == MipStatus.PENDING) "View Sealed MIP Letter" else "Send MIP Letter",
                  color = MioColors.RoseAccent,
                )
              },
              leadingIcon = {
                Icon(Icons.Outlined.FavoriteBorder, contentDescription = null, tint = MioColors.RoseAccent)
              },
              onClick = {
                onDismissOverflowMenu()
                onOpenProfileOrActions()
              },
            )
            DropdownMenuItem(
              text = { Text(MioCopy.DELETE_CHATS_OPTION, color = MioColors.DangerEmber) },
              leadingIcon = {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = MioColors.DangerEmber)
              },
              onClick = {
                onDismissOverflowMenu()
                onDeleteChats()
              },
              modifier = Modifier.testTag("menu_delete_chats"),
            )
            DropdownMenuItem(
              text = {
                Text(
                  text = if (chat.blockedByMe) "Unblock @${chat.partnerUsername}" else "Block @${chat.partnerUsername}",
                  color = MioColors.DangerEmber,
                )
              },
              leadingIcon = {
                Icon(Icons.Outlined.Block, contentDescription = null, tint = MioColors.DangerEmber)
              },
              onClick = {
                onDismissOverflowMenu()
                onToggleBlock()
              },
            )
            DropdownMenuItem(
              text = { Text("Report user", color = MioColors.DangerEmber) },
              leadingIcon = {
                Icon(Icons.Outlined.Shield, contentDescription = null, tint = MioColors.DangerEmber)
              },
              onClick = {
                onDismissOverflowMenu()
                onReport()
              },
            )
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SwipeableMessageRow(
  message: ChatMessage,
  isMine: Boolean,
  showStatusLabel: Boolean,
  readReceiptsEnabled: Boolean = true,
  useWallpaperMode: Boolean,
  isHiddenForFlight: Boolean = false,
  voicePlaybackState: com.example.core.media.VoicePlaybackState = com.example.core.media.VoicePlaybackState(),
  onToggleVoicePlayPause: (String, Long) -> Unit = { _, _ -> },
  onReportBubbleBounds: (Rect) -> Unit = {},
  onSwipeToReply: () -> Unit,
  onOpenActions: () -> Unit,
  onRetryFailed: () -> Unit,
  onReplyQuoteClicked: (String) -> Unit,
) {
  val density = LocalDensity.current
  val thresholdPx = with(density) { MioConstants.SWIPE_REPLY_THRESHOLD_DP.dp.toPx() }
  val dragOffsetX = remember(message.id) { Animatable(0f) }
  val scope = rememberCoroutineScope()

  Box(
    modifier = Modifier
      .fillMaxWidth()
      .alpha(if (isHiddenForFlight) 0f else 1f)
      .pointerInput(message.id, message.deletedForEveryone) {
        if (message.deletedForEveryone) return@pointerInput
        detectHorizontalDragGestures(
          onHorizontalDrag = { change, dragAmount ->
            change.consume()
            val target = (dragOffsetX.value + dragAmount).coerceIn(0f, thresholdPx * 1.25f)
            scope.launch { dragOffsetX.snapTo(target) }
          },
          onDragEnd = {
            if (dragOffsetX.value >= thresholdPx * 0.85f) {
              onSwipeToReply()
            }
            scope.launch {
              dragOffsetX.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
            }
          },
          onDragCancel = {
            scope.launch {
              dragOffsetX.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
            }
          },
        )
      },
  ) {
    // Reply icon revealed during swipe
    val swipeProgress = (dragOffsetX.value / thresholdPx).coerceIn(0f, 1f)
    if (swipeProgress > 0.08f) {
      Icon(
        imageVector = Icons.AutoMirrored.Outlined.Reply,
        contentDescription = null,
        tint = MioColors.RoseAccent,
        modifier = Modifier
          .align(Alignment.CenterStart)
          .padding(start = MioSpacing.xs)
          .alpha(swipeProgress),
      )
    }

    Column(
      modifier = Modifier
        .fillMaxWidth()
        .offset { IntOffset(dragOffsetX.value.roundToInt(), 0) },
      horizontalAlignment = if (isMine) Alignment.End else Alignment.Start,
    ) {
      Box(
        modifier = Modifier
          .widthIn(max = 310.dp)
          .onGloballyPositioned { coords ->
            if (coords.isAttached) {
              val pos = coords.positionInRoot()
              val sz = coords.size
              if (sz.width > 0 && sz.height > 0) {
                onReportBubbleBounds(
                  Rect(
                    left = pos.x,
                    top = pos.y,
                    right = pos.x + sz.width.toFloat(),
                    bottom = pos.y + sz.height.toFloat(),
                  )
                )
              }
            }
          },
      ) {
        val bubbleShape = RoundedCornerShape(
          topStart = MioRadii.bubble,
          topEnd = MioRadii.bubble,
          bottomStart = if (isMine) MioRadii.bubble else 6.dp,
          bottomEnd = if (isMine) 6.dp else MioRadii.bubble,
        )

        val bubbleModifier = Modifier
          .clip(bubbleShape)
          .then(
            if (message.deletedForEveryone) {
              Modifier.background(MioColors.CardSurface.copy(alpha = 0.7f))
            } else if (isMine) {
              if (useWallpaperMode) {
                Modifier.background(MioColors.WallpaperSentBubble)
              } else {
                Modifier.background(MioColors.PureBlackSentBubbleFill)
              }
            } else {
              if (useWallpaperMode) {
                Modifier.background(MioColors.WallpaperReceivedBubble)
              } else {
                Modifier.background(MioColors.PureBlackReceivedBubble)
              }
            }
          )
          .then(
            if (!useWallpaperMode && !message.deletedForEveryone) {
              Modifier
            } else {
              Modifier
            }
          )
          .combinedClickable(
            onClick = {},
            onLongClick = onOpenActions,
            onDoubleClick = { if (!message.deletedForEveryone) onOpenActions() },
          )
          .testTag("message_bubble_${message.id}")

        Column(modifier = bubbleModifier) {
          if (message.deletedForEveryone) {
            Text(
              text = MioCopy.DELETED_FOR_EVERYONE_LABEL,
              style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
              color = MioColors.MutedText,
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            )
          } else {
            message.replyQuote?.let { quote ->
              Surface(
                shape = RoundedCornerShape(MioRadii.sm),
                color = Color.Black.copy(alpha = 0.35f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(top = 8.dp, start = 8.dp, end = 8.dp)
                  .clickable { onReplyQuoteClicked(quote.messageId) },
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = MioSpacing.xs, vertical = 6.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(MioSpacing.xs),
                ) {
                  if (!quote.storyImageUrl.isNullOrBlank()) {
                    coil.compose.AsyncImage(
                      model = quote.storyImageUrl,
                      contentDescription = MioCopy.STORY_REPLY_PREFIX,
                      contentScale = ContentScale.Crop,
                      modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MioColors.PureBlack),
                    )
                  }
                  Column(modifier = Modifier.weight(1f, fill = false)) {
                    Text(
                      text = quote.senderName,
                      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                      color = MioColors.RoseAccent,
                    )
                    Text(
                      text = quote.snippet,
                      style = MaterialTheme.typography.labelMedium,
                      color = MioColors.PrimaryText.copy(alpha = 0.85f),
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                }
              }
            }

            when (val content = message.content) {
              is MessageContent.Text -> {
                Row(
                  modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                  verticalAlignment = Alignment.Bottom,
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  Text(
                    text = content.body,
                    style = MaterialTheme.typography.bodyLarge.copy(
                      fontSize = 15.sp,
                      lineHeight = 21.sp,
                    ),
                    color = Color.White,
                    modifier = Modifier.weight(1f, fill = false),
                  )
                  Text(
                    text = formatMessageTimeOnly(message.timestampMs),
                    style = MaterialTheme.typography.labelSmall.copy(
                      fontSize = 11.sp,
                      color = if (useWallpaperMode) MioColors.BubbleTimestamp else MioColors.MutedText,
                    ),
                    modifier = Modifier.padding(bottom = 1.dp),
                  )
                }
              }
              is MessageContent.Mood -> {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MioSpacing.sm),
                  ) {
                    MoodCatArtwork(mood = content.mood, size = 44.dp)
                    Column(modifier = Modifier.weight(1f, fill = false)) {
                      Text(
                        text = "${content.mood.label} Cat",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = content.mood.accentColor,
                      )
                      Text(
                        text = content.caption.ifBlank { content.mood.tagline },
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                        color = Color.White,
                      )
                    }
                  }
                  Spacer(Modifier.height(4.dp))
                  Text(
                    text = formatMessageTimeOnly(message.timestampMs),
                    style = MaterialTheme.typography.labelSmall.copy(
                      fontSize = 11.sp,
                      color = if (useWallpaperMode) MioColors.BubbleTimestamp else MioColors.MutedText,
                    ),
                    modifier = Modifier.align(Alignment.End),
                  )
                }
              }
              is MessageContent.Voice -> {
                VoiceMessageBubbleContent(
                  messageId = message.id,
                  filePath = content.filePath,
                  durationMs = content.durationMs,
                  timestampLabel = formatMessageTimeOnly(message.timestampMs),
                  useWallpaperMode = useWallpaperMode,
                  playbackState = voicePlaybackState,
                  onTogglePlayPause = {
                    onToggleVoicePlayPause(content.filePath, content.durationMs)
                  },
                )
              }
            }
          }
        }
      }

      // Reactions row
      if (!message.deletedForEveryone && message.reactions.isNotEmpty()) {
        val grouped = message.reactions.values.groupingBy { it }.eachCount()
        Row(
          modifier = Modifier.padding(top = 2.dp, start = 4.dp, end = 4.dp),
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          grouped.forEach { (emoji, count) ->
            Surface(
              shape = RoundedCornerShape(MioRadii.pill),
              color = MioColors.CardSurface,
              border = BorderStroke(1.dp, MioColors.SubtleBorder),
              modifier = Modifier.clickable { onOpenActions() },
            ) {
              Text(
                text = if (count > 1) "$emoji $count" else emoji,
                style = MaterialTheme.typography.labelSmall,
                color = MioColors.PrimaryText,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
              )
            }
          }
        }
      }

      // Status receipt text
      if (showStatusLabel) {
        val effectiveStatus = if (!readReceiptsEnabled && message.status == MessageStatus.READ) {
          MessageStatus.DELIVERED
        } else {
          message.status
        }
        val isFailed = effectiveStatus == MessageStatus.FAILED
        Text(
          text = if (isFailed) "${effectiveStatus.label} · ${MioCopy.STATUS_RETRY_SUFFIX}" else effectiveStatus.label,
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
          color = when (effectiveStatus) {
            MessageStatus.READ -> MioColors.TwilightBlue
            MessageStatus.FAILED -> MioColors.DangerEmber
            else -> if (useWallpaperMode) MioColors.BubbleTimestamp else MioColors.MutedText
          },
          modifier = Modifier
            .then(if (isFailed) Modifier.clickable { onRetryFailed() } else Modifier)
            .padding(top = 2.dp, end = 4.dp)
            .testTag("message_status_${message.id}"),
        )
      }
    }
  }
}

/**
 * Replicated Message Composer Bar matching Image 1:
 * Capsule/Pill dark container with "Your Message..." and squircle send button in pure black dock.
 */
@Composable
private fun MessageComposerBar(
  textFieldState: TextFieldState,
  selectedMood: CatMood?,
  moodPickerOpen: Boolean,
  pillRecoilScale: Float,
  pillRecoilAlpha: Float,
  onPillBoundsChanged: (Rect) -> Unit,
  onTextAreaOffsetXChanged: (Float) -> Unit,
  onTextChanged: (String) -> Unit,
  onToggleMoodPicker: () -> Unit,
  onEnterVoiceMode: () -> Unit,
  onSend: () -> Unit,
) {
  val text = textFieldState.text.toString()
  val showSendButton = text.isNotEmpty() || selectedMood != null || !FeatureFlags.VOICE_NOTES
  val canSend = text.trim().isNotEmpty() || selectedMood != null
  var latestPillLeftInRoot by remember { mutableFloatStateOf(0f) }

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .background(MioColors.PureBlack)
      .padding(horizontal = 16.dp, vertical = 10.dp),
  ) {
    if (text.length >= MioConstants.MESSAGE_COUNTER_THRESHOLD) {
      Text(
        text = "${text.length} / ${MioConstants.MAX_MESSAGE_LENGTH}",
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
        color = if (text.length >= MioConstants.MAX_MESSAGE_LENGTH) MioColors.DangerEmber else MioColors.MutedText,
        modifier = Modifier
          .align(Alignment.End)
          .padding(bottom = 4.dp, end = 4.dp),
      )
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      // Main pill container matching Image 1
      Surface(
        shape = RoundedCornerShape(MioRadii.pill),
        color = MioColors.ComposerPillFill,
        border = BorderStroke(1.dp, MioColors.ComposerPillBorder),
        modifier = Modifier
          .weight(1f)
          .heightIn(min = 52.dp)
          .onGloballyPositioned { coords ->
            if (coords.isAttached) {
              val pos = coords.positionInRoot()
              val sz = coords.size
              val bounds = Rect(
                left = pos.x,
                top = pos.y,
                right = pos.x + sz.width.toFloat(),
                bottom = pos.y + sz.height.toFloat(),
              )
              latestPillLeftInRoot = bounds.left
              onPillBoundsChanged(bounds)
            }
          }
          .graphicsLayer {
            scaleX = pillRecoilScale
            scaleY = pillRecoilScale
            alpha = pillRecoilAlpha
          },
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(
            onClick = onToggleMoodPicker,
            modifier = Modifier
              .size(28.dp)
              .testTag("toggle_mood_picker_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Mood,
              contentDescription = "Choose mood cat",
              tint = if (moodPickerOpen || selectedMood != null) MioColors.RoseAccent else MioColors.ComposerHintText,
              modifier = Modifier.size(21.dp),
            )
          }

          Spacer(Modifier.width(8.dp))

          Box(
            modifier = Modifier
              .weight(1f)
              .onGloballyPositioned { coords ->
                val offsetX = (coords.positionInRoot().x - latestPillLeftInRoot).coerceAtLeast(0f)
                onTextAreaOffsetXChanged(offsetX)
              },
            contentAlignment = Alignment.CenterStart,
          ) {
            if (text.isEmpty()) {
              Text(
                text = if (selectedMood != null) "Add note to ${selectedMood.label} cat..." else MioCopy.COMPOSER_HINT,
                style = MaterialTheme.typography.bodyLarge.copy(
                  fontSize = 15.sp,
                  lineHeight = 21.sp,
                ),
                color = MioColors.ComposerHintText,
              )
            }
            TypingFadeTextField(
              state = textFieldState,
              textStyle = MaterialTheme.typography.bodyLarge.copy(
                color = Color.White,
                fontSize = 15.sp,
                lineHeight = 21.sp,
              ),
              maskColor = MioColors.ComposerPillFill,
              cursorBrush = SolidColor(MioColors.RoseAccent),
              maxLength = MioConstants.MAX_MESSAGE_LENGTH,
              maxLines = 4,
              onTextChanged = onTextChanged,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("message_composer_input"),
            )
          }
        }
      }

      // Rounded squircle Send / Mic Button
      if (showSendButton) {
        Surface(
          shape = RoundedCornerShape(22.dp),
          color = if (canSend) MioColors.RoseAccent else MioColors.ComposerSendIdle,
          modifier = Modifier
            .size(52.dp)
            .clip(RoundedCornerShape(22.dp))
            .clickable(enabled = canSend, onClick = onSend)
            .testTag("send_message_button"),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.AutoMirrored.Outlined.Send,
              contentDescription = "Send",
              tint = if (canSend) MioColors.PureBlack else MioColors.ComposerSendIconIdle,
              modifier = Modifier.size(20.dp),
            )
          }
        }
      } else {
        Surface(
          shape = RoundedCornerShape(22.dp),
          color = MioColors.ComposerPillFill,
          border = BorderStroke(1.dp, MioColors.ComposerPillBorder),
          modifier = Modifier
            .size(52.dp)
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onEnterVoiceMode)
            .testTag("composer_mic_button"),
        ) {
          Box(contentAlignment = Alignment.Center) {
            CompositionLocalProvider(LocalContentColor provides MioColors.PrimaryText) {
              MioMicIcon(contentDescription = MioCopy.VOICE_MIC_DESC)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun PendingChatBanner(
  chat: ChatThreadPreview,
  myUid: String,
  useWallpaperMode: Boolean,
  onAccept: () -> Unit,
  onDecline: () -> Unit,
) {
  Surface(
    color = if (useWallpaperMode) MioColors.WallpaperHeaderPill else MioColors.CardSurface,
    border = BorderStroke(1.dp, MioColors.SubtleBorder),
    shape = RoundedCornerShape(MioRadii.md),
    modifier = Modifier
      .fillMaxWidth()
      .padding(MioSpacing.md),
  ) {
    Column(modifier = Modifier.padding(MioSpacing.md)) {
      if (chat.initiatorUid == myUid) {
        Text(
          text = MioCopy.PENDING_OUTGOING_BANNER,
          style = MaterialTheme.typography.bodyMedium,
          color = MioColors.MutedText,
        )
      } else {
        Text(
          text = "@${chat.partnerUsername} ${MioCopy.PENDING_INCOMING_BANNER}",
          style = MaterialTheme.typography.bodyMedium,
          color = MioColors.PrimaryText,
        )
        Spacer(Modifier.height(MioSpacing.sm))
        Row(horizontalArrangement = Arrangement.spacedBy(MioSpacing.sm)) {
          OutlinedButton(
            onClick = onDecline,
            border = BorderStroke(1.dp, MioColors.SubtleBorder),
            modifier = Modifier
              .weight(1f)
              .heightIn(min = MioSpacing.minTouchTarget),
          ) {
            Text("Decline", color = MioColors.MutedText)
          }
          Button(
            onClick = onAccept,
            colors = ButtonDefaults.buttonColors(containerColor = MioColors.RoseAccent),
            modifier = Modifier
              .weight(1f)
              .heightIn(min = MioSpacing.minTouchTarget),
          ) {
            Text("Accept", color = MioColors.PureBlack, fontWeight = FontWeight.Bold)
          }
        }
      }
    }
  }
}

@Composable
private fun ReplyPreviewBar(
  quote: ReplyQuote,
  onClear: () -> Unit,
) {
  Surface(
    color = MioColors.CardSurface,
    border = BorderStroke(1.dp, MioColors.SubtleBorder),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = MioSpacing.md, vertical = MioSpacing.xs),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = Icons.AutoMirrored.Outlined.Reply,
        contentDescription = null,
        tint = MioColors.RoseAccent,
        modifier = Modifier.size(18.dp),
      )
      Spacer(Modifier.width(MioSpacing.xs))
      if (!quote.storyImageUrl.isNullOrBlank()) {
        coil.compose.AsyncImage(
          model = quote.storyImageUrl,
          contentDescription = MioCopy.STORY_REPLY_PREFIX,
          contentScale = ContentScale.Crop,
          modifier = Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(MioColors.PureBlack),
        )
        Spacer(Modifier.width(MioSpacing.xs))
      }
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "Replying to ${quote.senderName}",
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
          color = MioColors.RoseAccent,
        )
        Text(
          text = quote.snippet,
          style = MaterialTheme.typography.labelMedium,
          color = MioColors.MutedText,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      IconButton(onClick = onClear) {
        Icon(Icons.Outlined.Close, contentDescription = "Cancel reply", tint = MioColors.MutedText)
      }
    }
  }
}

@Composable
private fun MoodCatPickerRow(
  selectedMood: CatMood?,
  onSelectMood: (CatMood) -> Unit,
) {
  Surface(
    color = MioColors.PureBlack,
    border = BorderStroke(1.dp, MioColors.SubtleBorder),
    modifier = Modifier.fillMaxWidth(),
  ) {
    LazyRow(
      contentPadding = PaddingValues(horizontal = MioSpacing.md, vertical = MioSpacing.xs),
      horizontalArrangement = Arrangement.spacedBy(MioSpacing.sm),
    ) {
      itemsIndexed(CatMood.entries) { _, mood ->
        val selected = selectedMood == mood
        Surface(
          shape = RoundedCornerShape(MioRadii.md),
          color = if (selected) MioColors.CardSurface else MioColors.PureBlack,
          border = BorderStroke(1.dp, if (selected) mood.accentColor else MioColors.SubtleBorder),
          modifier = Modifier
            .heightIn(min = MioSpacing.minTouchTarget)
            .clip(RoundedCornerShape(MioRadii.md))
            .clickable { onSelectMood(mood) }
            .testTag("mood_cat_${mood.id}"),
        ) {
          Column(
            modifier = Modifier.padding(horizontal = MioSpacing.sm, vertical = MioSpacing.xs),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            MoodCatArtwork(mood = mood, size = 36.dp)
            Spacer(Modifier.height(2.dp))
            Text(
              text = mood.label,
              style = MaterialTheme.typography.labelSmall,
              color = if (selected) mood.accentColor else MioColors.PrimaryText,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun ScrollToBottomButton(
  unreadCount: Int,
  useWallpaperMode: Boolean,
  onClick: () -> Unit,
) {
  Box(
    modifier = Modifier.size(MioSpacing.minTouchTarget),
    contentAlignment = Alignment.BottomEnd,
  ) {
    Surface(
      shape = CircleShape,
      color = if (useWallpaperMode) MioColors.WallpaperHeaderPill else MioColors.CardSurface,
      border = BorderStroke(MioSpacing.hairline, MioColors.SubtleBorder),
      modifier = Modifier
        .size(MioSpacing.scrollToBottomButtonSize)
        .align(Alignment.Center)
        .clip(CircleShape)
        .clickable(onClick = onClick)
        .testTag("scroll_to_bottom_button"),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          painter = painterResource(id = R.drawable.ic_scroll_down_chevron),
          contentDescription = MioCopy.SCROLL_TO_BOTTOM_DESC,
          tint = MioColors.PrimaryText,
          modifier = Modifier.size(MioSpacing.scrollToBottomIconSize),
        )
      }
    }

    if (unreadCount > 0) {
      val badgeText = if (unreadCount > MioConstants.MAX_UNREAD_BADGE_COUNT) {
        MioCopy.UNREAD_BADGE_OVERFLOW
      } else {
        unreadCount.toString()
      }
      Surface(
        shape = CircleShape,
        color = MioColors.RoseAccent,
        border = BorderStroke(MioSpacing.badgeBorder, MioColors.PureBlack),
        modifier = Modifier
          .align(Alignment.TopEnd)
          .defaultMinSize(
            minWidth = MioSpacing.scrollToBottomBadgeMinSize,
            minHeight = MioSpacing.scrollToBottomBadgeMinSize,
          )
          .semantics(mergeDescendants = true) {}
          .testTag("scroll_to_bottom_unread_badge"),
      ) {
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier.padding(horizontal = MioSpacing.scrollToBottomBadgeHorizontalPad),
        ) {
          Text(
            text = badgeText,
            style = MaterialTheme.typography.labelSmall.copy(
              fontSize = 10.sp,
              fontWeight = FontWeight.Bold,
            ),
            color = MioColors.PureBlack,
            maxLines = 1,
          )
        }
      }
    }
  }
}

@Composable
private fun ActionSheetItem(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  label: String,
  tint: Color = MioColors.PrimaryText,
  onClick: () -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = MioSpacing.minTouchTarget)
      .clip(RoundedCornerShape(MioRadii.md))
      .clickable(onClick = onClick)
      .padding(horizontal = MioSpacing.sm, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(MioSpacing.sm),
  ) {
    Icon(imageVector = icon, contentDescription = label, tint = tint)
    Text(text = label, style = MaterialTheme.typography.bodyLarge, color = tint)
  }
}

private fun formatMessageTimeOnly(timeMs: Long): String {
  return SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(timeMs))
}

private fun formatMessageDayTime(timeMs: Long): String {
  return SimpleDateFormat("MMM d · h:mm a", Locale.getDefault()).format(Date(timeMs))
}

internal fun formatLastActive(
  lastActiveMs: Long,
  nowMs: Long = System.currentTimeMillis(),
): String {
  if (lastActiveMs <= 0L) return ""
  val locale = Locale.getDefault()
  val nowCal = Calendar.getInstance().apply { timeInMillis = nowMs }
  val lastCal = Calendar.getInstance().apply { timeInMillis = lastActiveMs }

  val nowMidnight = (nowCal.clone() as Calendar).apply {
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
  }
  val lastMidnight = (lastCal.clone() as Calendar).apply {
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
  }
  val daysDiff = ((nowMidnight.timeInMillis - lastMidnight.timeInMillis + 43_200_000L) / 86_400_000L).toInt()
  val timeStr = SimpleDateFormat("h:mm a", locale).format(Date(lastActiveMs)).lowercase(locale)

  return when {
    daysDiff <= 0 -> "${MioCopy.ACTIVE_ON_PREFIX} $timeStr today"
    daysDiff == 1 -> "${MioCopy.ACTIVE_ON_PREFIX} $timeStr yesterday"
    daysDiff in 2..6 -> {
      val weekday = SimpleDateFormat("EEE", locale).format(Date(lastActiveMs))
      "${MioCopy.ACTIVE_ON_PREFIX} $weekday at $timeStr"
    }
    nowCal.get(Calendar.YEAR) == lastCal.get(Calendar.YEAR) -> {
      val dateStr = SimpleDateFormat("MMM d", locale).format(Date(lastActiveMs))
      "${MioCopy.ACTIVE_ON_PREFIX} $dateStr"
    }
    else -> {
      val dateStr = SimpleDateFormat("MMM d, yyyy", locale).format(Date(lastActiveMs))
      "${MioCopy.ACTIVE_ON_PREFIX} $dateStr"
    }
  }
}
