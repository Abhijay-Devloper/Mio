package com.example.ui.chats

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.MainActivity
import com.example.R
import com.example.core.config.MioConstants
import com.example.core.config.MioCopy
import com.example.core.media.ImageUploadStage
import com.example.core.media.StoryGallerySaver
import com.example.core.notifications.MioNotificationHelper
import com.example.data.model.ChatListThreadMeta
import com.example.data.model.ChatMuteDuration
import com.example.data.model.ChatReminderPreset
import com.example.data.model.ChatRequestStatus
import com.example.data.model.ChatThreadPreview
import com.example.data.model.MessageStatus
import com.example.data.model.OwnerStoryGroup
import com.example.data.model.StoryItem
import com.example.data.model.StoryViewRecord
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.model.UsernameClaim
import com.example.ui.components.MioEmptyState
import com.example.ui.components.MioErrorState
import com.example.ui.components.MioLoadingState
import com.example.ui.components.WaxSealEmblem
import com.example.ui.components.rememberCachedAvatarRequest
import com.example.ui.theme.MioColors
import com.example.ui.theme.MioRadii
import com.example.ui.theme.MioSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatListScreen(
  myProfile: UserProfile,
  chatsState: UiState<List<ChatThreadPreview>>,
  storyGroups: List<OwnerStoryGroup> = emptyList(),
  partnerAvatarUrls: Map<String, String> = emptyMap(),
  storyViews: Map<String, Set<String>> = emptyMap(),
  storyViewRecords: Map<String, List<StoryViewRecord>> = emptyMap(),
  storyViewerProfiles: Map<String, UserProfile> = emptyMap(),
  onRecordStoryView: (StoryItem) -> Unit = {},
  onObserveActiveStory: (StoryItem?) -> Unit = {},
  storyUploadStage: ImageUploadStage = ImageUploadStage.IDLE,
  storyUploadError: String? = null,
  storyViewerNotice: String? = null,
  storyToastMessage: String? = null,
  saveToGalleryDefault: Boolean = true,
  searchResult: UsernameClaim?,
  searchError: String?,
  isSearching: Boolean,
  actionMessage: String?,
  chatWallpaperPath: String?,
  contentPadding: PaddingValues,
  initialOpenConnectDialog: Boolean = false,
  onConnectDialogDismissed: () -> Unit = {},
  onOpenChat: (String, Boolean) -> Unit,
  onOpenUserProfile: (uid: String, username: String, displayName: String) -> Unit = { _, _, _ -> },
  onDeleteChatHistory: (ChatThreadPreview) -> Unit,
  onSearchExactUsername: (String) -> Unit,
  onClearSearch: () -> Unit,
  onSendChatRequest: (UsernameClaim) -> Unit,
  onRespondToRequest: (String, Boolean) -> Unit,
  onPostStory: (Uri, () -> Unit) -> Unit = { _, done -> done() },
  onInvalidStoryFormat: (String) -> Unit = {},
  onToggleStoryLike: (StoryItem) -> Unit = {},
  onDeleteStory: (StoryItem) -> Unit = {},
  onSendStoryReply: (StoryItem, String) -> Unit = { _, _ -> },
  onClearStoryViewerNotice: () -> Unit = {},
  onClearStoryToast: () -> Unit = {},
  onClearStoryUploadError: () -> Unit = {},
  onRefreshStories: () -> Unit = {},
  onOpenStoryGroup: ((String) -> Unit)? = null,
  unreadNotificationCount: Int = 0,
  onOpenNotifications: () -> Unit = {},
  chatMetaMap: Map<String, ChatListThreadMeta> = emptyMap(),
  onTogglePinChat: (String) -> Unit = {},
  onToggleManualUnread: (String, Boolean) -> Unit = { _, _ -> },
  onMuteMessages: (String, ChatMuteDuration) -> Unit = { _, _ -> },
  onUnmuteMessages: (String) -> Unit = {},
  onMuteCalls: (String, ChatMuteDuration) -> Unit = { _, _ -> },
  onUnmuteCalls: (String) -> Unit = {},
  onSetReminder: (String, ChatReminderPreset) -> Unit = { _, _ -> },
  onClearReminder: (String) -> Unit = {},
  onShortcutFeedback: (String) -> Unit = {},
  onRetry: () -> Unit,
  onDismissActionMessage: () -> Unit,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val haptic = LocalHapticFeedback.current
  val scope = androidx.compose.runtime.rememberCoroutineScope()
  var showConnectDialog by rememberSaveable(initialOpenConnectDialog) { mutableStateOf(initialOpenConnectDialog) }
  var searchQuery by rememberSaveable { mutableStateOf("") }
  var longPressedChatId by rememberSaveable { mutableStateOf<String?>(null) }
  var longPressedChatBoundsInRoot by remember { mutableStateOf(Rect.Zero) }
  var isOptionMenuOverlayActive by remember { mutableStateOf(false) }
  var confirmDeleteChatId by rememberSaveable { mutableStateOf<String?>(null) }
  var pendingStoryUri by remember { mutableStateOf<Uri?>(null) }
  var viewingStoryOwnerUid by rememberSaveable { mutableStateOf<String?>(null) }
  var viewedStoryIds by rememberSaveable { mutableStateOf(setOf<String>()) }
  var showShortcutDoneToast by remember { mutableStateOf(false) }
  val chatListBackdropLayer = rememberGraphicsLayer()
  var chatListBackdropOriginInRoot by remember { mutableStateOf(Offset.Zero) }
  val shouldCaptureBackdrop = longPressedChatId != null || isOptionMenuOverlayActive
  val listState = rememberLazyListState()

  DisposableEffect(context) {
    val receiver = object : BroadcastReceiver() {
      override fun onReceive(ctx: Context?, intent: Intent?) {
        if (intent?.action == ACTION_CHAT_SHORTCUT_PINNED) {
          showShortcutDoneToast = true
        }
      }
    }
    val filter = IntentFilter(ACTION_CHAT_SHORTCUT_PINNED)
    ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    onDispose {
      runCatching { context.unregisterReceiver(receiver) }
    }
  }
  val nowMs by produceState(initialValue = System.currentTimeMillis()) {
    while (true) {
      kotlinx.coroutines.delay(60_000L)
      value = System.currentTimeMillis()
    }
  }

  // Zero-permission Photo Picker restricted to images only (excludes video & audio completely).
  // Future update note: Audio-with-photos and video stories will be supported in a later update.
  val storyPhotoPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri ->
    if (uri != null) {
      scope.launch {
        val valid = StoryGallerySaver.validateStoryImageFormat(context, uri)
        if (valid.isSuccess) {
          onClearStoryUploadError()
          pendingStoryUri = uri
        } else {
          onInvalidStoryFormat(valid.exceptionOrNull()?.message ?: MioCopy.STORY_INVALID_FORMAT_ERROR)
        }
      }
    }
  }

  LaunchedEffect(Unit) {
    onRefreshStories()
  }

  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        onRefreshStories()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
    }
  }

  LaunchedEffect(initialOpenConnectDialog) {
    if (initialOpenConnectDialog) {
      showConnectDialog = true
    }
  }

  val wallpaperBitmap = com.example.ui.components.rememberSampledLocalBitmap(
    filePath = chatWallpaperPath,
    maxEdgePx = 1600,
  )

  val allSuccessChats = (chatsState as? UiState.Success)?.data.orEmpty()
  val longPressedChat = longPressedChatId?.let { id -> allSuccessChats.firstOrNull { it.chatId == id } }
  val confirmDeleteChat = confirmDeleteChatId?.let { id -> allSuccessChats.firstOrNull { it.chatId == id } }
  val longPressedMeta = longPressedChat?.let { chatMetaMap[it.chatId] } ?: ChatListThreadMeta()

  Box(modifier = Modifier.fillMaxSize()) {
    BoxWithConstraints(
      modifier = Modifier
        .fillMaxSize()
        .background(MioColors.PureBlack),
    ) {
      val targetHeaderHeight = if (constraints.hasBoundedHeight) {
        (maxHeight * 0.40f).coerceAtLeast(216.dp)
      } else {
        366.dp
      }
      Column(
        modifier = Modifier
          .fillMaxSize()
          .onGloballyPositioned { coords ->
            if (coords.isAttached) {
              chatListBackdropOriginInRoot = coords.positionInRoot()
            }
          }
        .drawWithContent {
          if (shouldCaptureBackdrop && size.width >= 1f && size.height >= 1f) {
            chatListBackdropLayer.record {
              this@drawWithContent.drawContent()
            }
            if (chatListBackdropLayer.size.width > 0 && chatListBackdropLayer.size.height > 0) {
              drawLayer(chatListBackdropLayer)
            } else {
              drawContent()
            }
          } else {
            drawContent()
          }
        },
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Column(
        modifier = Modifier
          .weight(1f)
          .widthIn(max = 680.dp)
          .fillMaxWidth(),
      ) {
        if (actionMessage != null) {
          LaunchedEffect(actionMessage) {
            kotlinx.coroutines.delay(4000L)
            onDismissActionMessage()
          }
          Surface(
            shape = RoundedCornerShape(MioRadii.md),
            color = MioColors.CardSurface,
            border = BorderStroke(1.dp, MioColors.SubtleBorder),
            modifier = Modifier
              .fillMaxWidth()
              .statusBarsPadding()
              .padding(horizontal = MioSpacing.md, vertical = MioSpacing.xs)
              .clickable { onDismissActionMessage() },
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
              modifier = Modifier.padding(start = MioSpacing.sm, top = MioSpacing.xs, bottom = MioSpacing.xs, end = MioSpacing.xs),
            ) {
              Text(
                text = actionMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = MioColors.PrimaryText,
                modifier = Modifier.weight(1f),
              )
              IconButton(
                onClick = onDismissActionMessage,
                modifier = Modifier.size(36.dp),
              ) {
                Icon(
                  imageVector = Icons.Outlined.Close,
                  contentDescription = "Dismiss",
                  tint = MioColors.MutedText,
                  modifier = Modifier.size(18.dp),
                )
              }
            }
          }
        }

        when (chatsState) {
          is UiState.Loading -> MioLoadingState("Gathering your conversations...")
          is UiState.Error -> MioErrorState(chatsState.message, onRetry = onRetry)
          is UiState.Success -> {
            val allChats = chatsState.data
            val storyGroupByOwnerUid = remember(storyGroups) {
              storyGroups.associateBy { it.ownerUid }
            }
            val filteredChats = remember(allChats, searchQuery) {
              if (searchQuery.isBlank()) {
                allChats
              } else {
                allChats.filter {
                  it.partnerDisplayName.contains(searchQuery, ignoreCase = true) ||
                    it.partnerUsername.contains(searchQuery, ignoreCase = true) ||
                    it.lastMessagePreview.contains(searchQuery, ignoreCase = true)
                }
              }
            }

            val incomingRequests = remember(filteredChats, myProfile.uid) {
              filteredChats.filter {
                it.status == ChatRequestStatus.PENDING && it.initiatorUid != myProfile.uid
              }
            }
            val acceptedChats = remember(filteredChats) {
              filteredChats.filter { it.status == ChatRequestStatus.ACCEPTED }
            }
            val activeAndOutgoing = remember(filteredChats, myProfile.uid, chatMetaMap) {
              filteredChats
                .filter {
                  it.status == ChatRequestStatus.ACCEPTED ||
                    (it.status == ChatRequestStatus.PENDING && it.initiatorUid == myProfile.uid)
                }
                .sortedByDescending { chatMetaMap[it.chatId]?.isPinned == true }
            }
            val myStoryGroup = storyGroupByOwnerUid[myProfile.uid]
            val sortedAcceptedChats = remember(acceptedChats, storyGroupByOwnerUid) {
              acceptedChats.sortedByDescending { chat ->
                val group = storyGroupByOwnerUid[chat.partnerUid]
                group != null && group.stories.isNotEmpty()
              }
            }

            LazyColumn(
              state = listState,
              modifier = Modifier
                .fillMaxSize()
                .testTag("chat_list_lazy_column"),
              contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 24.dp),
            ) {
              // Top Rounded Header Card covering 40% of the screen ("Let's Stay Connected")
              item(key = "top_header_card") {
                Box(
                  modifier = Modifier
                    .fillMaxWidth()
                    .height(targetHeaderHeight)
                    .background(
                      color = MioColors.CardSurface,
                      shape = RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp),
                    )
                    .testTag("chat_list_top_header_card"),
                ) {
                  if (wallpaperBitmap != null) {
                    androidx.compose.foundation.Image(
                      bitmap = wallpaperBitmap.asImageBitmap(),
                      contentDescription = null,
                      contentScale = ContentScale.Crop,
                      modifier = Modifier
                        .matchParentSize()
                        .clip(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp)),
                    )
                    // Subtle upper fade for status bar legibility without covering the middle
                    Box(
                      modifier = Modifier
                        .fillMaxWidth()
                        .height((targetHeaderHeight * 0.24f).coerceAtMost(84.dp))
                        .align(Alignment.TopCenter)
                        .background(
                          Brush.verticalGradient(
                            colors = listOf(MioColors.PureBlack.copy(alpha = 0.45f), Color.Transparent)
                          )
                        )
                    )
                    // Smooth lower scrim behind heading and contact circles
                    Box(
                      modifier = Modifier
                        .fillMaxWidth()
                        .height(targetHeaderHeight * 0.65f)
                        .align(Alignment.BottomCenter)
                        .clip(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp))
                        .background(
                          Brush.verticalGradient(
                            colors = listOf(
                              Color.Transparent,
                              MioColors.CardSurface.copy(alpha = 0.48f),
                              MioColors.CardSurface.copy(alpha = 0.88f),
                              MioColors.CardSurface,
                            )
                          )
                        )
                    )
                  }

                  Column(
                    modifier = Modifier
                      .fillMaxSize()
                      .statusBarsPadding()
                      .padding(bottom = 16.dp),
                    verticalArrangement = Arrangement.Top,
                  ) {
                    Spacer(modifier = Modifier.weight(1f))

                    // Large Bold Heading: "Let's Stay Connected" (~0.5cm above the story circles)
                    Row(
                      modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                      verticalAlignment = Alignment.Top,
                      horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                      Text(
                        text = "Let's Stay\nConnected !",
                        style = MaterialTheme.typography.headlineLarge.copy(
                          fontSize = 32.sp,
                          fontWeight = FontWeight.Bold,
                          lineHeight = 36.sp,
                        ),
                        color = MioColors.PrimaryText,
                        modifier = Modifier.testTag("chat_list_header_title"),
                      )
                    }

                    // 13dp spacer + 6dp top inset inside the 78dp circle item = 19dp (~0.3 cm) above the 66dp circle
                    Spacer(modifier = Modifier.height(13.dp))

                    // Horizontal 24-Hour Stories Row: own story item first, followed by chat partners sorted with active stories at the start
                    LazyRow(
                      modifier = Modifier
                        .fillMaxWidth()
                        .wrapContentHeight(),
                      contentPadding = PaddingValues(horizontal = 16.dp),
                      horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        item(key = "own_story_item") {
                          OwnStoryStripItem(
                            myProfile = myProfile,
                            myStoryGroup = myStoryGroup,
                            uploadStage = storyUploadStage,
                            viewedStoryIds = viewedStoryIds,
                            onClickAdd = {
                              storyPhotoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                              )
                            },
                            onClickView = {
                              if (myStoryGroup != null) {
                                viewedStoryIds = viewedStoryIds + myStoryGroup.stories.map { it.id }
                                onRefreshStories()
                                onClearStoryViewerNotice()
                                if (onOpenStoryGroup != null) {
                                  onOpenStoryGroup(myStoryGroup.ownerUid)
                                } else {
                                  viewingStoryOwnerUid = myStoryGroup.ownerUid
                                }
                              }
                            },
                          )
                        }

                      items(sortedAcceptedChats, key = { "chat_partner_story_${it.chatId}" }) { chat ->
                        val group = storyGroupByOwnerUid[chat.partnerUid]
                        val hasStory = group != null && group.stories.isNotEmpty()
                        val isViewed = hasStory && group != null && group.stories.all { viewedStoryIds.contains(it.id) }
                        ChatPartnerStoryItem(
                          chat = chat,
                          storyGroup = group,
                          partnerAvatarUrl = partnerAvatarUrls[chat.partnerUid].orEmpty(),
                          isViewed = isViewed,
                          onClick = {
                            if (hasStory && group != null) {
                              viewedStoryIds = viewedStoryIds + group.stories.map { it.id }
                              onClearStoryViewerNotice()
                              if (onOpenStoryGroup != null) {
                                onOpenStoryGroup(group.ownerUid)
                              } else {
                                viewingStoryOwnerUid = group.ownerUid
                              }
                            } else {
                              onOpenChat(chat.chatId, false)
                            }
                          },
                        )
                      }
                    }
                  }

                  // Top-right Notification Bell Icon with red dot & count (1..99, then 99+)
                  Box(
                    modifier = Modifier
                      .align(Alignment.TopEnd)
                      .statusBarsPadding()
                      .padding(top = 8.dp, end = 8.dp),
                  ) {
                    IconButton(
                      onClick = onOpenNotifications,
                      modifier = Modifier.testTag("chat_list_notifications_button"),
                    ) {
                      Box(
                        modifier = Modifier.size(36.dp),
                        contentAlignment = Alignment.Center,
                      ) {
                        Icon(
                          painter = painterResource(id = R.drawable.ic_notifications_bell),
                          contentDescription = MioCopy.NOTIFICATIONS_BELL_DESC,
                          tint = MioColors.PrimaryText,
                          modifier = Modifier.size(24.dp),
                        )
                        if (unreadNotificationCount > 0) {
                          val badgeLabel = if (unreadNotificationCount > MioConstants.MAX_NOTIFICATION_BADGE_COUNT) {
                            MioCopy.UNREAD_BADGE_OVERFLOW
                          } else {
                            unreadNotificationCount.toString()
                          }
                          Surface(
                            shape = CircleShape,
                            color = MioColors.NotificationRed,
                            border = BorderStroke(1.5.dp, MioColors.CardSurface),
                            modifier = Modifier
                              .align(Alignment.TopEnd)
                              .heightIn(min = 18.dp)
                              .testTag("chat_list_notifications_badge"),
                          ) {
                            Box(
                              contentAlignment = Alignment.Center,
                              modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                            ) {
                              Text(
                                text = badgeLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                  fontSize = 10.sp,
                                  lineHeight = 12.sp,
                                  fontWeight = FontWeight.Bold,
                                ),
                                color = MioColors.PrimaryText,
                                maxLines = 1,
                              )
                            }
                          }
                        }
                      }
                    }
                  }
                }
              }

              // Spacer below top card
              item(key = "spacer_below_card") {
                Spacer(Modifier.height(MioSpacing.md))
              }

              // 4. Chat List / Requests on Pure Black Background
              if (incomingRequests.isEmpty() && activeAndOutgoing.isEmpty()) {
                item(key = "empty_state") {
                  Box(
                    modifier = Modifier
                      .fillMaxWidth()
                      .padding(vertical = MioSpacing.xxl),
                    contentAlignment = Alignment.Center,
                  ) {
                    MioEmptyState(
                      title = MioCopy.EMPTY_CHATS_TITLE,
                      body = MioCopy.EMPTY_CHATS_BODY,
                      actionLabel = MioCopy.CONNECT_CTA,
                      onAction = { showConnectDialog = true },
                    )
                  }
                }
              } else {
                if (incomingRequests.isNotEmpty()) {
                  item(key = "requests_header") {
                    Text(
                      text = MioCopy.REQUESTS_HEADER,
                      style = MaterialTheme.typography.labelMedium,
                      color = MioColors.RoseAccent,
                      modifier = Modifier.padding(start = MioSpacing.md, end = MioSpacing.md, top = MioSpacing.sm, bottom = MioSpacing.xxs),
                    )
                  }
                  items(incomingRequests, key = { "req_${it.chatId}" }) { invite ->
                    Box(modifier = Modifier.padding(start = MioSpacing.md, end = MioSpacing.md, top = 4.dp, bottom = 4.dp)) {
                      IncomingRequestCard(
                        chat = invite,
                        onOpenProfile = {
                          onOpenUserProfile(invite.partnerUid, invite.partnerUsername, invite.partnerDisplayName)
                        },
                        onAccept = { onRespondToRequest(invite.chatId, true) },
                        onDecline = { onRespondToRequest(invite.chatId, false) },
                      )
                    }
                  }
                }

                items(activeAndOutgoing, key = { it.chatId }) { chat ->
                  val resolvedPartnerAvatar = partnerAvatarUrls[chat.partnerUid].orEmpty()
                    .ifBlank { storyGroupByOwnerUid[chat.partnerUid]?.ownerAvatarUrl.orEmpty() }
                  val threadMeta = chatMetaMap[chat.chatId] ?: ChatListThreadMeta()
                  var rowBounds by remember { mutableStateOf(Rect.Zero) }
                  ChatListRow(
                    chat = chat,
                    myUid = myProfile.uid,
                    partnerAvatarUrl = resolvedPartnerAvatar,
                    meta = threadMeta,
                    nowMs = nowMs,
                    modifier = Modifier.onGloballyPositioned { coords ->
                      if (coords.isAttached) {
                        rowBounds = coords.boundsInRoot()
                      }
                    },
                    onClick = { onOpenChat(chat.chatId, false) },
                    onAvatarClick = {
                      onOpenUserProfile(chat.partnerUid, chat.partnerUsername, chat.partnerDisplayName)
                    },
                    onLongClick = {
                      haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                      longPressedChatBoundsInRoot = rowBounds
                      longPressedChatId = chat.chatId
                    },
                  )
                }
              }
            }
          }
        }
      }
    }
  }

    ChatListOptionMenuOverlay(
      visible = longPressedChat != null,
      chat = longPressedChat,
      meta = longPressedMeta,
      anchorBoundsInRoot = longPressedChatBoundsInRoot,
      backdropLayer = chatListBackdropLayer,
      backdropOriginInRoot = chatListBackdropOriginInRoot,
      onTogglePin = { chat -> onTogglePinChat(chat.chatId) },
      onToggleUnread = { chat, currentlyUnread ->
        onToggleManualUnread(chat.chatId, currentlyUnread)
      },
      onMuteMessages = { chat, duration -> onMuteMessages(chat.chatId, duration) },
      onUnmuteMessages = { chat -> onUnmuteMessages(chat.chatId) },
      onMuteCalls = { chat, duration -> onMuteCalls(chat.chatId, duration) },
      onUnmuteCalls = { chat -> onUnmuteCalls(chat.chatId) },
      onSetReminder = { chat, preset -> onSetReminder(chat.chatId, preset) },
      onClearReminder = { chat -> onClearReminder(chat.chatId) },
      onAddShortcut = { chat ->
        val avatarUrl = partnerAvatarUrls[chat.partnerUid].orEmpty()
          .ifBlank { storyGroups.firstOrNull { it.ownerUid == chat.partnerUid }?.ownerAvatarUrl.orEmpty() }
        scope.launch {
          requestPinnedChatShortcut(
            context = context,
            chat = chat,
            avatarUrl = avatarUrl,
            onUnsupported = { onShortcutFeedback(MioCopy.CHAT_SHORTCUT_UNSUPPORTED) },
          )
        }
      },
      onDeleteChat = { chat -> confirmDeleteChatId = chat.chatId },
      onDismiss = { longPressedChatId = null },
      onActiveStateChanged = { active -> isOptionMenuOverlayActive = active },
      extraBottomInsetDp = contentPadding.calculateBottomPadding(),
    )

    if (showShortcutDoneToast) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(Color.Transparent),
        contentAlignment = Alignment.Center,
      ) {
        Surface(
          shape = RoundedCornerShape(20.dp),
          color = Color.Black.copy(alpha = 0.80f),
          modifier = Modifier
            .padding(16.dp)
            .testTag("shortcut_done_toast"),
        ) {
          Text(
            text = MioCopy.CHAT_SHORTCUT_DONE_TOAST,
            style = MaterialTheme.typography.bodySmall.copy(
              fontSize = 13.5.sp,
              fontWeight = FontWeight.Medium,
            ),
            color = Color.White,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
          )
        }
      }
      LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(500L)
        showShortcutDoneToast = false
      }
    }

    storyToastMessage?.let { msg ->
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(Color.Transparent),
        contentAlignment = Alignment.Center,
      ) {
        Surface(
          shape = RoundedCornerShape(20.dp),
          color = Color.Black.copy(alpha = 0.75f),
          modifier = Modifier
            .padding(16.dp)
            .testTag("story_toast_overlay"),
        ) {
          Text(
            text = msg,
            style = MaterialTheme.typography.bodySmall.copy(
              fontSize = 13.sp,
              fontWeight = FontWeight.Medium,
            ),
            color = Color.White,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
          )
        }
      }
      LaunchedEffect(msg) {
        kotlinx.coroutines.delay(1750L)
        onClearStoryToast()
      }
    }
  }

  if (confirmDeleteChat != null) {
    AlertDialog(
      onDismissRequest = { confirmDeleteChatId = null },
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
            onDeleteChatHistory(confirmDeleteChat)
            confirmDeleteChatId = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = MioColors.DangerEmber),
          modifier = Modifier
            .heightIn(min = MioSpacing.minTouchTarget)
            .testTag("confirm_list_delete_chats_button"),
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
          onClick = { confirmDeleteChatId = null },
          modifier = Modifier.heightIn(min = MioSpacing.minTouchTarget),
        ) {
          Text("Cancel", color = MioColors.MutedText)
        }
      },
    )
  }

  if (showConnectDialog) {
    ConnectExactUsernameDialog(
      searchResult = searchResult,
      searchError = searchError,
      isSearching = isSearching,
      onSearch = onSearchExactUsername,
      onSendRequest = { claim ->
        onSendChatRequest(claim)
        showConnectDialog = false
        onConnectDialogDismissed()
      },
      onDismiss = {
        onClearSearch()
        showConnectDialog = false
        onConnectDialogDismissed()
      },
    )
  }

  pendingStoryUri?.let { uri ->
    PostStoryConfirmDialog(
      imageUri = uri,
      saveToGalleryDefault = saveToGalleryDefault,
      uploadStage = storyUploadStage,
      uploadError = storyUploadError,
      onDismiss = {
        onClearStoryUploadError()
        pendingStoryUri = null
      },
      onConfirmPost = {
        onPostStory(uri) {
          onClearStoryUploadError()
          pendingStoryUri = null
        }
      },
    )
  }

  val activeStoryGroup = if (onOpenStoryGroup == null) {
    viewingStoryOwnerUid?.let { uid ->
      storyGroups.firstOrNull { it.ownerUid == uid }
    }
  } else {
    null
  }
  if (activeStoryGroup != null) {
    val canReply = allSuccessChats.any {
      it.partnerUid == activeStoryGroup.ownerUid &&
        it.status == ChatRequestStatus.ACCEPTED &&
        !it.isBlockedAny
    }
    StoryViewerDialog(
      group = activeStoryGroup,
      myUid = myProfile.uid,
      canReplyInChat = canReply,
      replyStatusNotice = storyViewerNotice,
      allStoryViews = storyViews,
      allStoryViewRecords = storyViewRecords,
      viewerProfiles = storyViewerProfiles,
      onRecordStoryView = onRecordStoryView,
      onObserveActiveStory = onObserveActiveStory,
      allChats = allSuccessChats,
      myProfile = myProfile,
      onOpenViewerProfile = onOpenUserProfile,
      onDismiss = {
        onObserveActiveStory(null)
        onClearStoryViewerNotice()
        viewingStoryOwnerUid = null
      },
      onToggleLike = onToggleStoryLike,
      onDeleteStory = onDeleteStory,
      onSendReply = onSendStoryReply,
      allGroups = storyGroups,
      onSwitchGroup = { nextGroup ->
        onClearStoryViewerNotice()
        viewingStoryOwnerUid = nextGroup.ownerUid
      },
    )
  }
}

@Composable
private fun IncomingRequestCard(
  chat: ChatThreadPreview,
  onOpenProfile: () -> Unit = {},
  onAccept: () -> Unit,
  onDecline: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(MioRadii.lg),
    color = MioColors.CardSurface,
    border = BorderStroke(1.dp, MioColors.SubtleBorder),
    shadowElevation = 6.dp,
    modifier = Modifier
      .fillMaxWidth()
      .testTag("incoming_request_${chat.chatId}"),
  ) {
    Column(modifier = Modifier.padding(MioSpacing.md)) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(MioRadii.sm))
          .clickable(onClick = onOpenProfile)
          .testTag("incoming_request_profile_${chat.chatId}"),
      ) {
        Text(
          text = chat.partnerDisplayName,
          style = MaterialTheme.typography.titleMedium,
          color = MioColors.PrimaryText,
        )
        Text(
          text = "@${chat.partnerUsername} ${MioCopy.PENDING_INCOMING_BANNER}",
          style = MaterialTheme.typography.bodyMedium,
          color = MioColors.MutedText,
        )
      }
      Spacer(Modifier.height(MioSpacing.sm))
      Row(horizontalArrangement = Arrangement.spacedBy(MioSpacing.sm)) {
        OutlinedButton(
          onClick = onDecline,
          border = BorderStroke(1.dp, MioColors.SubtleBorder),
          modifier = Modifier
            .weight(1f)
            .heightIn(min = MioSpacing.minTouchTarget)
            .testTag("decline_request_${chat.chatId}"),
        ) {
          Text("Decline", color = MioColors.MutedText)
        }
        Button(
          onClick = onAccept,
          colors = ButtonDefaults.buttonColors(
            containerColor = MioColors.RoseAccent,
            contentColor = MioColors.PureBlack,
          ),
          modifier = Modifier
            .weight(1f)
            .heightIn(min = MioSpacing.minTouchTarget)
            .testTag("accept_request_${chat.chatId}"),
        ) {
          Text("Accept", fontWeight = FontWeight.Bold)
        }
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatListRow(
  chat: ChatThreadPreview,
  myUid: String,
  partnerAvatarUrl: String = "",
  meta: ChatListThreadMeta = ChatListThreadMeta(),
  nowMs: Long = System.currentTimeMillis(),
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
  onAvatarClick: () -> Unit = {},
  onLongClick: () -> Unit,
) {
  val hasUnreadCount = chat.unreadCount > 0
  val isUnread = hasUnreadCount || meta.isMarkedUnread
  val isMuted = meta.areMessagesMuted(nowMs)
  val hasReminder = meta.hasActiveReminder(nowMs)
  val isMe = chat.lastMessageSenderUid == myUid
  val rawPreview = chat.lastMessagePreview
  val previewText = when {
    chat.partnerTyping -> MioCopy.TYPING_INDICATOR
    isMe && rawPreview.isNotBlank() -> "You: $rawPreview"
    else -> rawPreview
  }

  Column(
    modifier = modifier
      .fillMaxWidth()
      .heightIn(min = 72.dp)
      .background(MioColors.PureBlack)
      .combinedClickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        onClick = onClick,
        onLongClick = onLongClick,
      )
      .padding(horizontal = MioSpacing.md)
      .testTag("chat_row_${chat.chatId}"),
    verticalArrangement = Arrangement.Center,
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(MioSpacing.md),
    ) {
      // 48dp Avatar circle with green online presence dot (tappable to view partner profile)
      Box(
        modifier = Modifier
          .size(48.dp)
          .testTag("chat_row_avatar_${chat.chatId}"),
      ) {
        Box(
          modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(MioColors.PureBlack)
            .clickable(onClick = onAvatarClick),
          contentAlignment = Alignment.Center,
        ) {
          if (partnerAvatarUrl.isNotBlank()) {
            val avatarRequest = rememberCachedAvatarRequest(url = partnerAvatarUrl, sizeDp = 48.dp)
            Icon(
              painter = painterResource(id = R.drawable.ic_chat_avatar),
              contentDescription = null,
              tint = Color.White,
              modifier = Modifier.size(24.dp),
            )
            AsyncImage(
              model = avatarRequest,
              contentDescription = chat.partnerDisplayName,
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize(),
            )
          } else if (chat.isMipActive) {
            WaxSealEmblem(size = 36.dp)
          } else {
            Icon(
              painter = painterResource(id = R.drawable.ic_chat_avatar),
              contentDescription = chat.partnerDisplayName,
              tint = Color.White,
              modifier = Modifier.size(24.dp),
            )
          }
        }
        if (partnerAvatarUrl.isNotBlank() && chat.isMipActive) {
          Box(modifier = Modifier.align(Alignment.TopEnd)) {
            WaxSealEmblem(size = 16.dp)
          }
        }
        // Green online status dot from RTDB /status/{partnerUid}
        if (chat.partnerOnline && chat.status == ChatRequestStatus.ACCEPTED && !chat.isBlockedAny) {
          Surface(
            shape = CircleShape,
            color = MioColors.OnlineGreen,
            border = BorderStroke(1.5.dp, MioColors.PureBlack),
            modifier = Modifier
              .align(Alignment.BottomEnd)
              .size(12.dp)
              .testTag("online_dot_${chat.chatId}"),
          ) {}
        }
      }

      // Name & preview
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.Center,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(
            text = chat.partnerDisplayName,
            style = MaterialTheme.typography.bodyLarge.copy(
              fontSize = 16.sp,
              fontWeight = FontWeight.Bold,
            ),
            color = MioColors.PrimaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        Spacer(Modifier.height(2.dp))

        val statusToShow = chat.lastMessageStatus?.takeIf {
          isMe &&
            chat.status == ChatRequestStatus.ACCEPTED &&
            !chat.isBlockedAny &&
            !chat.partnerTyping &&
            chat.lastMessageTimeMs > 0L
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
          Text(
            text = previewText,
            style = MaterialTheme.typography.bodyMedium.copy(
              fontWeight = if (isUnread) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (chat.partnerTyping) MioColors.RoseAccent else MioColors.MutedText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
          )
          if (statusToShow != null) {
            val status = statusToShow
            if (previewText.isNotBlank()) {
              Text(
                text = "·",
                style = MaterialTheme.typography.bodyMedium,
                color = MioColors.MutedText,
              )
            }
            Text(
              text = status.label,
              style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                fontWeight = if (status == MessageStatus.READ) FontWeight.SemiBold else FontWeight.Normal,
              ),
              color = when (status) {
                MessageStatus.READ -> MioColors.TwilightBlue
                MessageStatus.FAILED -> MioColors.DangerEmber
                else -> MioColors.MutedText
              },
              modifier = Modifier.testTag("chat_list_status_${chat.chatId}"),
            )
          }
        }

        val showOnlinePresence = chat.status == ChatRequestStatus.ACCEPTED &&
          !chat.isBlockedAny &&
          chat.partnerOnline
        val lastActiveLabel = remember(
          showOnlinePresence,
          chat.status,
          chat.isBlockedAny,
          chat.partnerLastActiveMs,
          nowMs,
        ) {
          if (
            !showOnlinePresence &&
            chat.status == ChatRequestStatus.ACCEPTED &&
            !chat.isBlockedAny &&
            chat.partnerLastActiveMs > 0L
          ) {
            formatLastActive(chat.partnerLastActiveMs, nowMs)
          } else {
            ""
          }
        }
        if (showOnlinePresence) {
          Spacer(Modifier.height(2.dp))
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.testTag("chat_list_presence_${chat.chatId}"),
          ) {
            Box(
              modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(MioColors.OnlineGreen),
            )
            Text(
              text = MioCopy.ACTIVE_NOW_LABEL,
              style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
              ),
              color = MioColors.OnlineGreen,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        } else if (lastActiveLabel.isNotBlank()) {
          Spacer(Modifier.height(2.dp))
          Text(
            text = lastActiveLabel,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
            color = MioColors.MutedText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("chat_list_presence_${chat.chatId}"),
          )
        }
      }

      // Right-aligned column: timestamp top, unread pill below
      val formattedTime = remember(chat.lastMessageTimeMs, nowMs) {
        if (chat.lastMessageTimeMs > 0L) formatChatTimestamp(chat.lastMessageTimeMs, nowMs) else ""
      }
      Column(
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.Center,
      ) {
        if (formattedTime.isNotEmpty()) {
          Text(
            text = formattedTime,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
            color = if (isUnread) MioColors.RoseAccent else MioColors.MutedText,
          )
        }
        if (isUnread || meta.isPinned || isMuted || hasReminder) {
          Spacer(Modifier.height(4.dp))
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
          ) {
            if (hasReminder) {
              Icon(
                imageVector = Icons.Outlined.Alarm,
                contentDescription = MioCopy.CHAT_OPTION_SET_REMINDER,
                tint = MioColors.MutedText,
                modifier = Modifier.size(13.dp),
              )
            }
            if (isMuted) {
              Icon(
                imageVector = Icons.AutoMirrored.Outlined.VolumeOff,
                contentDescription = MioCopy.CHAT_OPTION_MUTE_MESSAGES,
                tint = MioColors.MutedText,
                modifier = Modifier.size(13.dp),
              )
            }
            if (meta.isPinned) {
              Icon(
                imageVector = Icons.Outlined.PushPin,
                contentDescription = MioCopy.CHAT_OPTION_PIN,
                tint = MioColors.MutedText,
                modifier = Modifier.size(13.dp),
              )
            }
            if (hasUnreadCount) {
              Surface(
                shape = CircleShape,
                color = MioColors.RoseAccent,
              ) {
                Text(
                  text = if (chat.unreadCount > 99) "99+" else chat.unreadCount.toString(),
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp),
                  color = MioColors.PureBlack,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                )
              }
            } else if (meta.isMarkedUnread) {
              Box(
                modifier = Modifier
                  .size(10.dp)
                  .clip(CircleShape)
                  .background(MioColors.RoseAccent)
                  .testTag("chat_manual_unread_dot_${chat.chatId}"),
              )
            }
          }
        }
      }
    }

    // 0.5dp bottom divider in subtle visible white
    Spacer(
      modifier = Modifier
        .fillMaxWidth()
        .height(0.5.dp)
        .background(MioColors.ChatListDivider)
    )
  }
}

@Composable
private fun ConnectExactUsernameDialog(
  searchResult: UsernameClaim?,
  searchError: String?,
  isSearching: Boolean,
  onSearch: (String) -> Unit,
  onSendRequest: (UsernameClaim) -> Unit,
  onDismiss: () -> Unit,
) {
  var query by rememberSaveable { mutableStateOf("") }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MioColors.CardSurface,
    title = {
      Text(
        text = MioCopy.CONNECT_CTA,
        style = MaterialTheme.typography.titleLarge,
        color = MioColors.PrimaryText,
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(MioSpacing.sm)) {
        Text(
          text = MioCopy.SEARCH_USERNAME_PROMPT,
          style = MaterialTheme.typography.bodyMedium,
          color = MioColors.MutedText,
        )
        OutlinedTextField(
          value = query,
          onValueChange = { input ->
            query = input.lowercase().filter { it in 'a'..'z' || it in '0'..'9' || it == '_' }
              .take(MioConstants.MAX_USERNAME_LENGTH)
          },
          prefix = { Text("@", color = MioColors.RoseAccent) },
          placeholder = { Text("exact_username") },
          singleLine = true,
          colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MioColors.RoseAccent,
            unfocusedBorderColor = MioColors.SubtleBorder,
            focusedTextColor = MioColors.PrimaryText,
            unfocusedTextColor = MioColors.PrimaryText,
          ),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("connect_username_input"),
        )

        if (isSearching) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MioSpacing.xs),
          ) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = MioColors.RoseAccent, strokeWidth = 2.dp)
            Text("Looking up handle...", style = MaterialTheme.typography.labelMedium, color = MioColors.MutedText)
          }
        }

        if (searchError != null) {
          Text(
            text = searchError,
            style = MaterialTheme.typography.bodyMedium,
            color = MioColors.MutedText,
          )
        }

        if (searchResult != null) {
          Surface(
            shape = RoundedCornerShape(MioRadii.md),
            color = MioColors.PureBlack,
            border = BorderStroke(1.dp, MioColors.SubtleBorder),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(MioSpacing.sm),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = searchResult.displayName,
                  style = MaterialTheme.typography.titleMedium,
                  color = MioColors.PrimaryText,
                )
                Text(
                  text = "@${searchResult.username}",
                  style = MaterialTheme.typography.labelMedium,
                  color = MioColors.RoseAccent,
                )
              }
              Button(
                onClick = { onSendRequest(searchResult) },
                colors = ButtonDefaults.buttonColors(containerColor = MioColors.RoseAccent),
                modifier = Modifier
                  .heightIn(min = MioSpacing.minTouchTarget)
                  .testTag("send_chat_request_button"),
              ) {
                Text("Invite", color = MioColors.PureBlack, fontWeight = FontWeight.Bold)
              }
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onSearch(query) },
        enabled = query.length >= MioConstants.MIN_USERNAME_LENGTH && !isSearching,
        colors = ButtonDefaults.buttonColors(containerColor = MioColors.RoseAccent),
        modifier = Modifier
          .heightIn(min = MioSpacing.minTouchTarget)
          .testTag("search_username_button"),
      ) {
        Icon(Icons.Outlined.Search, contentDescription = "Find", modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text("Find", color = MioColors.PureBlack, fontWeight = FontWeight.Bold)
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.heightIn(min = MioSpacing.minTouchTarget),
      ) {
        Text("Close", color = MioColors.MutedText)
      }
    },
  )
}

fun formatChatTimestamp(
  timeMs: Long,
  nowMs: Long = System.currentTimeMillis(),
): String {
  if (timeMs <= 0L) return ""
  val diff = nowMs - timeMs
  val dayMs = 86_400_000L
  return if (diff < dayMs) {
    SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(timeMs))
  } else if (diff < 7 * dayMs) {
    SimpleDateFormat("EEE", Locale.getDefault()).format(Date(timeMs))
  } else {
    SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(timeMs))
  }
}

private const val ACTION_CHAT_SHORTCUT_PINNED = "com.example.action.CHAT_SHORTCUT_PINNED"

private suspend fun requestPinnedChatShortcut(
  context: Context,
  chat: ChatThreadPreview,
  avatarUrl: String,
  onUnsupported: () -> Unit,
) {
  if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
    onUnsupported()
    return
  }

  val shortcutIcon = withContext(Dispatchers.IO) {
    loadCircularAvatarBitmap(context, avatarUrl, sizePx = 256)?.let { bitmap ->
      IconCompat.createWithBitmap(bitmap)
    }
  } ?: IconCompat.createWithResource(context, R.drawable.ic_chat_avatar)

  val launchIntent = Intent(context, MainActivity::class.java).apply {
    action = Intent.ACTION_VIEW
    putExtra(MioNotificationHelper.EXTRA_OPEN_CHAT_ID, chat.chatId)
    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
  }
  val shortcutLabel = chat.partnerDisplayName.ifBlank { "@${chat.partnerUsername}" }.take(25)
  val shortcutInfo = ShortcutInfoCompat.Builder(context, "mio_chat_${chat.chatId}")
    .setShortLabel(shortcutLabel)
    .setLongLabel(shortcutLabel)
    .setIcon(shortcutIcon)
    .setIntent(launchIntent)
    .build()

  val callbackIntent = Intent(ACTION_CHAT_SHORTCUT_PINNED).apply {
    setPackage(context.packageName)
  }
  val pendingFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
  } else {
    PendingIntent.FLAG_UPDATE_CURRENT
  }
  val successCallback = PendingIntent.getBroadcast(
    context,
    chat.chatId.hashCode(),
    callbackIntent,
    pendingFlags,
  )

  val requested = runCatching {
    ShortcutManagerCompat.requestPinShortcut(context, shortcutInfo, successCallback.intentSender)
  }.getOrDefault(false)

  if (!requested) {
    onUnsupported()
  }
}

private suspend fun loadCircularAvatarBitmap(
  context: Context,
  avatarUrl: String,
  sizePx: Int,
): Bitmap? {
  if (avatarUrl.isBlank()) return null
  return runCatching {
    val request = ImageRequest.Builder(context)
      .data(avatarUrl)
      .size(sizePx, sizePx)
      .allowHardware(false)
      .build()
    val result = context.imageLoader.execute(request) as? SuccessResult ?: return@runCatching null
    val drawable = result.drawable
    val srcBitmap = if (drawable is BitmapDrawable && drawable.bitmap != null) {
      drawable.bitmap
    } else {
      val w = drawable.intrinsicWidth.coerceAtLeast(1)
      val h = drawable.intrinsicHeight.coerceAtLeast(1)
      Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
        val c = Canvas(bmp)
        drawable.setBounds(0, 0, c.width, c.height)
        drawable.draw(c)
      }
    }
    cropToCircleBitmap(srcBitmap, sizePx)
  }.getOrNull()
}

private fun cropToCircleBitmap(source: Bitmap, sizePx: Int): Bitmap {
  val output = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
  val canvas = Canvas(output)
  val paint = Paint(Paint.ANTI_ALIAS_FLAG)
  val shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
  val scale = maxOf(
    sizePx.toFloat() / source.width.toFloat().coerceAtLeast(1f),
    sizePx.toFloat() / source.height.toFloat().coerceAtLeast(1f),
  )
  val dx = (sizePx - source.width * scale) * 0.5f
  val dy = (sizePx - source.height * scale) * 0.5f
  val matrix = Matrix().apply {
    setScale(scale, scale)
    postTranslate(dx, dy)
  }
  shader.setLocalMatrix(matrix)
  paint.shader = shader
  val radius = sizePx * 0.5f
  canvas.drawCircle(radius, radius, radius, paint)
  return output
}

