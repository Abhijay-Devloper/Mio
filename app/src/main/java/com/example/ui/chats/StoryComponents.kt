package com.example.ui.chats

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SpeakerNotesOff
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VolumeOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import com.example.R
import com.example.core.config.MioCopy
import com.example.core.media.ImageUploadStage
import com.example.core.media.StoryGallerySaver
import com.example.core.media.WebpImageCompressor
import com.example.data.model.ChatRequestStatus
import com.example.data.model.ChatThreadPreview
import com.example.data.model.OwnerStoryGroup
import com.example.data.model.StoryItem
import com.example.data.model.StoryViewRecord
import com.example.data.model.UserProfile
import com.example.ui.components.rememberCachedAvatarRequest
import com.example.ui.components.rememberCachedMediaRequest
import com.example.ui.components.rememberCachedThumbnailRequest
import com.example.ui.theme.MioColors
import com.example.ui.theme.MioRadii
import com.example.ui.theme.MioSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Own story strip item: displays user's profile photo with a static upper-right white pill arc
 * when stories are active, and always shows a static dashed-circle '+' badge.
 */
@Composable
fun OwnStoryStripItem(
  myProfile: UserProfile,
  myStoryGroup: OwnerStoryGroup?,
  uploadStage: ImageUploadStage,
  viewedStoryIds: Set<String> = emptySet(),
  onClickAdd: () -> Unit,
  onClickView: () -> Unit,
) {
  val isBusy = uploadStage != ImageUploadStage.IDLE
  val hasActiveStories = myStoryGroup != null && myStoryGroup.stories.isNotEmpty()
  val showDot = hasActiveStories && !myStoryGroup.stories.all { viewedStoryIds.contains(it.id) }

  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    modifier = Modifier.testTag("own_story_strip_item"),
  ) {
    if (hasActiveStories) {
      Box(
        modifier = Modifier.size(78.dp),
        contentAlignment = Alignment.Center,
      ) {
        // Tapping the avatar circle opens the Story Viewer to view your story
        Box(
          modifier = Modifier
            .size(66.dp)
            .clip(CircleShape)
            .clickable(enabled = !isBusy, onClick = onClickView),
          contentAlignment = Alignment.Center,
        ) {
          StoryAvatarCircle(
            avatarUrl = myProfile.resolvedAvatarUrl(),
            contentDescription = "Your story",
            size = 66.dp,
          )
        }

        DashedAddStoryBadge(
          contentDescription = "Add new story",
          modifier = Modifier
            .align(Alignment.BottomEnd)
            .clickable(enabled = !isBusy, onClick = onClickAdd),
        )
      }
    } else {
      Box(
        modifier = Modifier.size(78.dp),
        contentAlignment = Alignment.Center,
      ) {
        Box(
          modifier = Modifier
            .size(66.dp)
            .clip(CircleShape)
            .clickable(enabled = !isBusy, onClick = onClickAdd),
          contentAlignment = Alignment.Center,
        ) {
          if (isBusy) {
            CircularProgressIndicator(
              color = MioColors.RoseAccent,
              strokeWidth = 2.dp,
              modifier = Modifier.size(24.dp),
            )
          } else {
            StoryAvatarCircle(
              avatarUrl = myProfile.resolvedAvatarUrl(),
              contentDescription = "Your story",
              size = 66.dp,
            )
          }
        }
        if (!isBusy) {
          DashedAddStoryBadge(
            contentDescription = "Add Story",
            modifier = Modifier
              .align(Alignment.BottomEnd)
              .clickable(enabled = true, onClick = onClickAdd),
          )
        }
      }
    }
    Spacer(Modifier.height(6.dp))
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center,
      modifier = Modifier.testTag("your_story_label_row"),
    ) {
      Text(
        text = MioCopy.STORY_YOUR_STORY_LABEL,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
        color = MioColors.PrimaryText,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
        modifier = Modifier.widthIn(max = 76.dp),
      )
      if (showDot) {
        Spacer(Modifier.width(3.dp))
        StoryPeachDot(
          modifier = Modifier.testTag("your_story_peach_dot"),
        )
      }
    }
  }
}

/**
 * Chat partner circle in the top story strip: displays profile photo (or default icon if blank)
 * and a dark green dot on the top right if they have active unviewed stories.
 * Tapping opens chat if no story, or story viewer if has story.
 */
@Composable
fun ChatPartnerStoryItem(
  chat: ChatThreadPreview,
  storyGroup: OwnerStoryGroup?,
  partnerAvatarUrl: String = "",
  isViewed: Boolean,
  onClick: () -> Unit,
) {
  val hasStory = storyGroup != null && storyGroup.stories.isNotEmpty()
  val showStoryDot = hasStory && !isViewed
  val resolvedAvatarUrl = partnerAvatarUrl.ifBlank { storyGroup?.ownerAvatarUrl.orEmpty() }

  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    modifier = Modifier
      .clickable(onClick = onClick)
      .testTag("chat_partner_story_${chat.partnerUid}"),
  ) {
    Box(
      modifier = Modifier.size(78.dp),
      contentAlignment = Alignment.Center,
    ) {
      Box(
        modifier = Modifier
          .size(66.dp)
          .clip(CircleShape),
        contentAlignment = Alignment.Center,
      ) {
        StoryAvatarCircle(
          avatarUrl = resolvedAvatarUrl,
          contentDescription = chat.partnerDisplayName,
          size = 66.dp,
        )
        if (showStoryDot) {
          Box(
            modifier = Modifier
              .fillMaxSize()
              .padding(top = 9.dp, end = 9.dp),
            contentAlignment = Alignment.TopEnd,
          ) {
            StoryGreenDot()
          }
        }
      }
    }
    Spacer(Modifier.height(6.dp))
    Text(
      text = "@${chat.partnerUsername}",
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
      color = MioColors.PrimaryText,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      textAlign = TextAlign.Center,
      modifier = Modifier.widthIn(max = 80.dp),
    )
  }
}

@Composable
fun StoryPeachDot(
  modifier: Modifier = Modifier,
) {
  Box(
    modifier = modifier
      .size(5.dp)
      .clip(CircleShape)
      .background(MioColors.StoryPeachDot),
  )
}

@Composable
private fun StoryGreenDot(
  modifier: Modifier = Modifier,
) {
  Box(
    modifier = modifier
      .size(5.dp)
      .clip(CircleShape)
      .background(MioColors.StoryUnseenDarkGreen),
  )
}

@Composable
private fun DashedAddStoryBadge(
  contentDescription: String,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier = modifier
      .size(24.dp)
      .clip(CircleShape)
      .background(MioColors.PureBlack),
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val strokeWidth = 1.5.dp.toPx()
      val inset = 1.dp.toPx() + strokeWidth / 2f
      val diameter = size.minDimension - inset * 2f
      val topLeft = Offset(
        (size.width - diameter) / 2f,
        (size.height - diameter) / 2f,
      )
      val arcSize = androidx.compose.ui.geometry.Size(diameter, diameter)
      val dashCount = 8
      val angleStep = 360f / dashCount
      val dashSweep = 20f

      for (i in 0 until dashCount) {
        drawArc(
          color = Color.White,
          startAngle = i * angleStep,
          sweepAngle = dashSweep,
          useCenter = false,
          topLeft = topLeft,
          size = arcSize,
          style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
        )
      }
    }
    Icon(
      imageVector = Icons.Outlined.Add,
      contentDescription = contentDescription,
      tint = Color.White,
      modifier = Modifier.size(14.dp),
    )
  }
}

@Composable
private fun StoryAvatarCircle(
  avatarUrl: String,
  contentDescription: String,
  size: androidx.compose.ui.unit.Dp = 66.dp,
) {
  Box(
    modifier = Modifier
      .size(size)
      .clip(CircleShape)
      .background(MioColors.PureBlack),
    contentAlignment = Alignment.Center,
  ) {
    val iconSize = (size.value * 0.52f).coerceAtLeast(14f).dp
    if (avatarUrl.isNotBlank()) {
      val avatarRequest = rememberCachedAvatarRequest(url = avatarUrl, sizeDp = size)
      Icon(
        painter = painterResource(id = R.drawable.ic_chat_avatar),
        contentDescription = null,
        tint = Color.White,
        modifier = Modifier.size(iconSize),
      )
      AsyncImage(
        model = avatarRequest,
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize().clip(CircleShape),
      )
    } else {
      Icon(
        painter = painterResource(id = R.drawable.ic_chat_avatar),
        contentDescription = contentDescription,
        tint = Color.White,
        modifier = Modifier.size(iconSize),
      )
    }
  }
}

/**
 * Confirmation & preview modal shown right after picking a story image (.png/.jpg/.jpeg/.gif).
 */
@Composable
fun PostStoryConfirmDialog(
  imageUri: Uri,
  saveToGalleryDefault: Boolean,
  uploadStage: ImageUploadStage,
  uploadError: String? = null,
  onDismiss: () -> Unit,
  onConfirmPost: () -> Unit,
) {
  val context = LocalContext.current
  var previewBitmap by remember(imageUri) { mutableStateOf<Bitmap?>(null) }
  LaunchedEffect(imageUri) {
    previewBitmap = WebpImageCompressor.decodeSampledPreview(context, imageUri, 900)
  }

  val isBusy = uploadStage != ImageUploadStage.IDLE
  AlertDialog(
    onDismissRequest = { if (!isBusy) onDismiss() },
    containerColor = MioColors.CardSurface,
    title = {
      Text(
        text = MioCopy.STORY_POST_CONFIRM_TITLE,
        style = MaterialTheme.typography.titleLarge,
        color = MioColors.PrimaryText,
      )
    },
    text = {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MioSpacing.sm),
      ) {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(3f / 4f)
            .clip(RoundedCornerShape(MioRadii.md))
            .background(MioColors.PureBlack),
          contentAlignment = Alignment.Center,
        ) {
          val bmp = previewBitmap
          if (bmp != null) {
            Image(
              bitmap = bmp.asImageBitmap(),
              contentDescription = "Story preview",
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize(),
            )
          } else {
            AsyncImage(
              model = imageUri,
              contentDescription = "Story preview",
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize(),
            )
          }
        }
        if (saveToGalleryDefault) {
          Text(
            text = MioCopy.STORY_SAVE_GALLERY_NOTE,
            style = MaterialTheme.typography.labelSmall,
            color = MioColors.MutedText,
          )
        }
        if (!uploadError.isNullOrBlank()) {
          Text(
            text = uploadError,
            style = MaterialTheme.typography.bodySmall,
            color = MioColors.DangerEmber,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
          )
        }
        if (isBusy) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MioSpacing.xs),
          ) {
            CircularProgressIndicator(color = MioColors.RoseAccent, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
            Text(
              text = if (uploadStage == ImageUploadStage.COMPRESSING) MioCopy.IMAGE_STATUS_COMPRESSING else MioCopy.IMAGE_STATUS_UPLOADING,
              style = MaterialTheme.typography.bodySmall,
              color = MioColors.PrimaryText,
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = onConfirmPost,
        enabled = !isBusy,
        colors = ButtonDefaults.buttonColors(containerColor = MioColors.RoseAccent),
        modifier = Modifier
          .heightIn(min = MioSpacing.minTouchTarget)
          .testTag("confirm_post_story_button"),
      ) {
        Text(MioCopy.STORY_POST_CTA, color = MioColors.PureBlack, fontWeight = FontWeight.Bold)
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        enabled = !isBusy,
        modifier = Modifier.heightIn(min = MioSpacing.minTouchTarget),
      ) {
        Text("Cancel", color = MioColors.MutedText)
      }
    },
  )
}

/**
 * Full-screen Story Viewer modeled after Instagram reference layout:
 * - Pure black root background covering status bar and bottom reply dock.
 * - Story Card with 18.dp rounded top corners and 12.dp rounded bottom corners.
 * - Adaptive gradient backdrop extracted from top/bottom dominant image colors.
 * - Segmented 2.dp progress bar with smooth duration animation and long-press pause.
 * - User Header Row: 32.dp avatar, 14.sp SemiBold username, 13.sp relative timestamp (e.g. "9h"), and two-line menu icon.
 * - Media display: edge-to-edge for 9:16 portrait; centered with 12.dp corners for landscape/non-9:16.
 * - Bottom Reply Dock: 44.dp input pill ("Send message"), 26.dp animated Heart icon, 26.dp Paper Plane share icon.
 * - Gestures: Tap right 70% next, tap left 30% prev, press-and-hold pause + hide overlays, swipe down dismiss.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoryViewerDialog(
  group: OwnerStoryGroup,
  myUid: String,
  canReplyInChat: Boolean,
  replyStatusNotice: String?,
  onDismiss: () -> Unit,
  onToggleLike: (StoryItem) -> Unit,
  onDeleteStory: (StoryItem) -> Unit,
  onSendReply: (StoryItem, String) -> Unit,
  allGroups: List<OwnerStoryGroup> = emptyList(),
  onSwitchGroup: (OwnerStoryGroup) -> Unit = {},
  allStoryViews: Map<String, Set<String>> = emptyMap(),
  allStoryViewRecords: Map<String, List<StoryViewRecord>> = emptyMap(),
  viewerProfiles: Map<String, UserProfile> = emptyMap(),
  onRecordStoryView: (StoryItem) -> Unit = {},
  onObserveActiveStory: (StoryItem?) -> Unit = {},
  allChats: List<ChatThreadPreview> = emptyList(),
  myProfile: UserProfile? = null,
  onOpenViewerProfile: (uid: String, username: String, displayName: String) -> Unit = { _, _, _ -> },
) {
  var currentIndex by rememberSaveable(group.ownerUid) { mutableIntStateOf(0) }
  val safeIndex = currentIndex.coerceIn(0, (group.stories.size - 1).coerceAtLeast(0))
  val currentStory = group.stories.getOrNull(safeIndex)

  LaunchedEffect(group.stories.size) {
    if (group.stories.isEmpty()) {
      onDismiss()
    } else if (currentIndex >= group.stories.size) {
      currentIndex = group.stories.lastIndex
    }
  }
  if (currentStory == null) return

  val isOwner = currentStory.ownerUid == myUid
  var showDeleteConfirm by rememberSaveable(currentStory.id) { mutableStateOf(false) }
  var showOptionsSheet by rememberSaveable(currentStory.id) { mutableStateOf(false) }
  var showShareDialog by rememberSaveable(currentStory.id) { mutableStateOf(false) }
  var showActivitySheet by rememberSaveable(group.ownerUid) { mutableStateOf(false) }
  var showSendSheet by rememberSaveable(currentStory.id) { mutableStateOf(false) }
  var showMentionSheet by rememberSaveable(currentStory.id) { mutableStateOf(false) }
  var showSettingsModal by rememberSaveable(currentStory.id) { mutableStateOf(false) }
  var isCommentingDisabled by rememberSaveable(currentStory.id) { mutableStateOf(false) }
  var selectedSendChatId by rememberSaveable(currentStory.id) { mutableStateOf("") }
  var mentionInput by rememberSaveable(currentStory.id) { mutableStateOf("") }
  var localActionToast by remember { mutableStateOf<String?>(null) }
  var activityFilterTab by rememberSaveable(group.ownerUid) { mutableIntStateOf(0) }
  var replyText by rememberSaveable(currentStory.id) { mutableStateOf("") }
  var isLongPressing by remember { mutableStateOf(false) }
  var storyProgress by rememberSaveable(group.ownerUid, currentStory.id) { mutableFloatStateOf(0f) }

  LaunchedEffect(localActionToast) {
    if (localActionToast != null) {
      delay(2200L)
      localActionToast = null
    }
  }

  // Subscribe to real-time updates for this story (real live like count) and its viewers subcollection (for owner)
  LaunchedEffect(currentStory.id) {
    onObserveActiveStory(currentStory)
  }
  DisposableEffect(Unit) {
    onDispose {
      onObserveActiveStory(null)
    }
  }

  // Record story view in Firestore when viewer (non-owner) opens the story
  LaunchedEffect(currentStory.id, isOwner) {
    if (!isOwner) {
      onRecordStoryView(currentStory)
    }
  }

  val firestoreViewRecords = allStoryViewRecords[currentStory.id].orEmpty()
  val storyRecordedViewUids = allStoryViews[currentStory.id].orEmpty()
  val activeLikerUids = currentStory.likes.filter { it.isNotBlank() && it != currentStory.ownerUid }.distinct()
  val totalViewerUids = (
    firestoreViewRecords.map { it.viewerUid } +
      storyRecordedViewUids +
      activeLikerUids
    ).filter { it.isNotBlank() && it != currentStory.ownerUid }.distinct()
  val totalViewsCount = totalViewerUids.size

  val viewRecordsByUid = remember(firestoreViewRecords) { firestoreViewRecords.associateBy { it.viewerUid } }
  val chatsByUid = remember(allChats) { allChats.associateBy { it.partnerUid } }
  val groupsByUid = remember(allGroups) { allGroups.associateBy { it.ownerUid } }

  val resolvedActivityPeople = remember(
    totalViewerUids,
    viewRecordsByUid,
    viewerProfiles,
    groupsByUid,
    chatsByUid,
    activeLikerUids,
  ) {
    totalViewerUids.map { uid ->
      val viewRec = viewRecordsByUid[uid]
      val publicProf = viewerProfiles[uid]
      val storyGrp = groupsByUid[uid]
      val chat = chatsByUid[uid]
      val resolvedAvatar = viewRec?.viewerAvatarUrl.orEmpty()
        .ifBlank { publicProf?.resolvedAvatarUrl().orEmpty() }
        .ifBlank { storyGrp?.ownerAvatarUrl.orEmpty() }
      val resolvedDisplay = viewRec?.viewerDisplayName.orEmpty()
        .ifBlank { publicProf?.displayName.orEmpty() }
        .ifBlank { chat?.partnerDisplayName.orEmpty() }
        .ifBlank { storyGrp?.ownerDisplayName.orEmpty() }
        .ifBlank { "Friend" }
      val resolvedUsername = viewRec?.viewerUsername.orEmpty()
        .ifBlank { publicProf?.username.orEmpty() }
        .ifBlank { chat?.partnerUsername.orEmpty() }
        .ifBlank { storyGrp?.ownerUsername.orEmpty() }
        .ifBlank { uid.take(8) }
      StoryActivityPerson(
        uid = uid,
        displayName = resolvedDisplay,
        username = resolvedUsername,
        avatarUrl = resolvedAvatar,
        viewedAtMs = viewRec?.viewedAtMs ?: 0L,
        hasLiked = uid in activeLikerUids,
      )
    }.sortedWith(
      compareByDescending<StoryActivityPerson> { it.hasLiked }
        .thenByDescending { it.viewedAtMs }
    )
  }

  val isPaused = isLongPressing ||
    showOptionsSheet ||
    showDeleteConfirm ||
    showShareDialog ||
    showActivitySheet ||
    showSendSheet ||
    showMentionSheet ||
    showSettingsModal

  // Smooth story timer: 5s per story, pauses on long-press or sheets
  LaunchedEffect(currentStory.id, isPaused, group.ownerUid) {
    if (isPaused) return@LaunchedEffect
    val totalDurationMs = 5000L
    val startProgress = storyProgress
    val startTime = System.currentTimeMillis()
    while (storyProgress < 1f) {
      delay(16L)
      if (isPaused) break
      val elapsed = System.currentTimeMillis() - startTime
      storyProgress = (startProgress + (elapsed.toFloat() / totalDurationMs)).coerceIn(0f, 1f)
    }
    if (storyProgress >= 1f && !isPaused) {
      if (safeIndex < group.stories.lastIndex) {
        storyProgress = 0f
        currentIndex = safeIndex + 1
      } else {
        val currentGroupIdx = allGroups.indexOfFirst { it.ownerUid == group.ownerUid }
        if (currentGroupIdx in 0 until allGroups.lastIndex) {
          storyProgress = 0f
          onSwitchGroup(allGroups[currentGroupIdx + 1])
        } else {
          onDismiss()
        }
      }
    }
  }

  // Adaptive Gradient Backdrop: extract top and bottom dominant muted colors
  val context = LocalContext.current
  var topColor by remember(currentStory.id) { mutableStateOf(Color(0xFF1E1424)) }
  var bottomColor by remember(currentStory.id) { mutableStateOf(Color(0xFF0C070F)) }
  var imageAspectRatio by remember(currentStory.id) { mutableFloatStateOf(0.5625f) }

  LaunchedEffect(currentStory.imageUrl) {
    if (currentStory.imageUrl.isBlank()) return@LaunchedEffect
    withContext(Dispatchers.IO) {
      runCatching {
        val request = ImageRequest.Builder(context)
          .data(currentStory.imageUrl)
          .allowHardware(false)
          .size(64, 64)
          .build()
        val result = context.imageLoader.execute(request)
        val drawable = result.drawable
        if (drawable is BitmapDrawable) {
          val bmp = drawable.bitmap
          imageAspectRatio = bmp.width.toFloat() / bmp.height.toFloat()
          val (top, bot) = extractMutedGradient(bmp)
          topColor = top
          bottomColor = bot
        }
      }
    }
  }

  // Swipe-down drag-to-close transition
  val coroutineScope = rememberCoroutineScope()
  val dragOffsetY = remember { Animatable(0f) }
  var isDragging by remember { mutableStateOf(false) }

  // Clean alpha animation for overlays during long-press
  val overlayAlpha by animateFloatAsState(
    targetValue = if (isLongPressing) 0f else 1f,
    animationSpec = tween(durationMillis = 180),
    label = "story_overlay_alpha",
  )

  BackHandler(onBack = onDismiss)

  val backgroundInteractionSource = remember { MutableInteractionSource() }
  // 1. SCREEN ARCHITECTURE: True full-screen edge-to-edge overlay covering status bar & bottom dock (no Dialog gap/clipping)
  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(Color.Black)
      .clickable(
        interactionSource = backgroundInteractionSource,
        indication = null,
        onClick = {},
      ),
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .statusBarsPadding()
        .imePadding(),
    ) {
      // MAIN STORY CARD (between top status bar and bottom reply bar)
        Box(
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .graphicsLayer {
              translationY = dragOffsetY.value
              alpha = (1f - (dragOffsetY.value / 600f)).coerceIn(0.2f, 1f)
            }
            .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 12.dp, bottomEnd = 12.dp))
            .background(Brush.verticalGradient(listOf(topColor, bottomColor)))
            .pointerInput(safeIndex, group.stories.size, currentStory.id) {
              val width = size.width
              val dismissThreshold = 120.dp.toPx()
              awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val downPos = down.position
                var isLongPressed = false
                var hasMovedVertically = false

                val longPressJob = coroutineScope.launch {
                  delay(220L)
                  if (!hasMovedVertically) {
                    isLongPressed = true
                    isLongPressing = true
                  }
                }

                while (true) {
                  val event = awaitPointerEvent()
                  val change = event.changes.firstOrNull { it.id == down.id } ?: break

                  if (!change.pressed) {
                    longPressJob.cancel()
                    if (isLongPressed) {
                      isLongPressing = false
                    } else if (hasMovedVertically) {
                      if (dragOffsetY.value > dismissThreshold) {
                        coroutineScope.launch {
                          dragOffsetY.animateTo(size.height.toFloat(), tween(160))
                          onDismiss()
                        }
                      } else {
                        coroutineScope.launch {
                          dragOffsetY.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
                        }
                      }
                      isDragging = false
                    } else {
                      // Tap gesture: left 30% vs right 70%
                      change.consume()
                      if (downPos.x < width * 0.30f) {
                        // Tap left 30%: previous story / previous user
                        storyProgress = 0f
                        if (safeIndex > 0) {
                          currentIndex = safeIndex - 1
                        } else {
                          val currentGroupIdx = allGroups.indexOfFirst { it.ownerUid == group.ownerUid }
                          if (currentGroupIdx > 0) {
                            onSwitchGroup(allGroups[currentGroupIdx - 1])
                          } else {
                            storyProgress = 0f
                          }
                        }
                      } else {
                        // Tap right 70%: next story / next user
                        storyProgress = 0f
                        if (safeIndex < group.stories.lastIndex) {
                          currentIndex = safeIndex + 1
                        } else {
                          val currentGroupIdx = allGroups.indexOfFirst { it.ownerUid == group.ownerUid }
                          if (currentGroupIdx in 0 until allGroups.lastIndex) {
                            onSwitchGroup(allGroups[currentGroupIdx + 1])
                          } else {
                            onDismiss()
                          }
                        }
                      }
                    }
                    break
                  } else {
                    val currentY = change.position.y
                    val deltaY = currentY - downPos.y
                    val deltaX = change.position.x - downPos.x
                    if (deltaY > 15f && Math.abs(deltaY) > Math.abs(deltaX) * 1.5f) {
                      longPressJob.cancel()
                      if (isLongPressed) {
                        isLongPressed = false
                        isLongPressing = false
                      }
                      hasMovedVertically = true
                      isDragging = true
                      change.consume()
                      coroutineScope.launch {
                        dragOffsetY.snapTo(deltaY.coerceAtLeast(0f))
                      }
                    } else if (isOwner && deltaY < -48.dp.toPx() && Math.abs(deltaY) > Math.abs(deltaX) * 1.5f) {
                      longPressJob.cancel()
                      if (isLongPressed) {
                        isLongPressed = false
                        isLongPressing = false
                      }
                      change.consume()
                      activityFilterTab = 0
                      showActivitySheet = true
                      break
                    }
                  }
                }
              }
            },
          contentAlignment = Alignment.Center,
        ) {
          // 3. CENTER STORY MEDIA
          val storyMediaRequest = rememberCachedMediaRequest(url = currentStory.imageUrl, maxEdgePx = 1440)
          val isNineSixteen = imageAspectRatio in 0.50f..0.62f
          if (isNineSixteen) {
            AsyncImage(
              model = storyMediaRequest,
              contentDescription = "${group.ownerDisplayName}'s story",
              contentScale = ContentScale.Crop,
              onSuccess = { state ->
                val drawable = state.result.drawable
                if (drawable is BitmapDrawable) {
                  imageAspectRatio = drawable.bitmap.width.toFloat() / drawable.bitmap.height.toFloat()
                }
              },
              modifier = Modifier
                .fillMaxSize()
                .testTag("story_viewer_image"),
            )
          } else {
            Box(
              modifier = Modifier.fillMaxSize(),
              contentAlignment = Alignment.Center,
            ) {
              AsyncImage(
                model = storyMediaRequest,
                contentDescription = "${group.ownerDisplayName}'s story",
                contentScale = ContentScale.Fit,
                onSuccess = { state ->
                  val drawable = state.result.drawable
                  if (drawable is BitmapDrawable) {
                    imageAspectRatio = drawable.bitmap.width.toFloat() / drawable.bitmap.height.toFloat()
                  }
                },
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 4.dp)
                  .clip(RoundedCornerShape(12.dp))
                  .testTag("story_viewer_image"),
              )
            }
          }

          // 2. TOP OVERLAY (PROGRESS BAR & USER HEADER)
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .align(Alignment.TopCenter)
              .graphicsLayer { alpha = overlayAlpha },
          ) {
            // Subtle top linear gradient scrim (~90dp height, black 35% alpha to transparent)
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .height(90.dp)
                .background(
                  Brush.verticalGradient(
                    colors = listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent),
                  )
                ),
            )

            Column(
              modifier = Modifier.fillMaxWidth(),
            ) {
              // Segmented Progress Bar: 8dp from top, 8dp horizontal padding, 4dp spacing, 2dp height
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(top = 8.dp, start = 8.dp, end = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                group.stories.forEachIndexed { idx, _ ->
                  val fillFraction = when {
                    idx < safeIndex -> 1f
                    idx == safeIndex -> storyProgress
                    else -> 0f
                  }
                  Box(
                    modifier = Modifier
                      .weight(1f)
                      .height(2.dp)
                      .clip(RoundedCornerShape(1.dp))
                      .background(Color.White.copy(alpha = 0.35f)),
                  ) {
                    if (fillFraction > 0f) {
                      Box(
                        modifier = Modifier
                          .fillMaxWidth(fillFraction)
                          .fillMaxHeight()
                          .background(Color.White),
                      )
                    }
                  }
                }
              }

              Spacer(Modifier.height(10.dp))

              // User Header Row (placed 10dp below progress bar, 12dp horizontal padding)
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  modifier = Modifier.weight(1f),
                ) {
                  // Left side: 32dp circular profile image
                  Box(
                    modifier = Modifier
                      .size(32.dp)
                      .clip(CircleShape)
                      .background(Color.White.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                  ) {
                    if (group.ownerAvatarUrl.isNotBlank()) {
                      val viewerHeaderAvatarRequest = rememberCachedAvatarRequest(url = group.ownerAvatarUrl, sizeDp = 32.dp)
                      AsyncImage(
                        model = viewerHeaderAvatarRequest,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().clip(CircleShape),
                      )
                    } else {
                      Icon(
                        painter = painterResource(id = R.drawable.ic_chat_avatar),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                      )
                    }
                  }

                  Spacer(Modifier.width(10.dp))

                  if (isOwner) {
                    val ownerUsernameRaw = group.ownerUsername.ifBlank { myProfile?.username.orEmpty() }
                    val ownerUsernameDisplay = if (ownerUsernameRaw.isNotBlank()) {
                      if (ownerUsernameRaw.startsWith("@")) ownerUsernameRaw else "@$ownerUsernameRaw"
                    } else {
                      "You"
                    }
                    Column(
                      verticalArrangement = Arrangement.Center,
                    ) {
                      Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                      ) {
                        Text(
                          text = ownerUsernameDisplay,
                          style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                          ),
                          color = Color.White,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                        Surface(
                          shape = RoundedCornerShape(4.dp),
                          color = Color.White.copy(alpha = 0.20f),
                        ) {
                          Text(
                            text = "You",
                            style = MaterialTheme.typography.labelSmall.copy(
                              fontSize = 10.sp,
                              fontWeight = FontWeight.Bold,
                            ),
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                          )
                        }
                      }
                      Text(
                        text = "${formatRelativeAge(currentStory.createdAtMs)} · ${formatRemainingHours(currentStory.expiresAtMs)}",
                        style = MaterialTheme.typography.bodySmall.copy(
                          fontSize = 12.sp,
                        ),
                        color = Color.White.copy(alpha = 0.70f),
                        maxLines = 1,
                      )
                    }
                  } else {
                    // Single-line bold white username (14.sp, SemiBold) + relative timestamp (13.sp, 70% opacity)
                    Text(
                      text = "@${group.ownerUsername}",
                      style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                      ),
                      color = Color.White,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                      text = formatRelativeAge(currentStory.createdAtMs),
                      style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 13.sp,
                      ),
                      color = Color.White.copy(alpha = 0.70f),
                      maxLines = 1,
                    )
                  }
                }
              }
            }
          }
        }

        // 4. BOTTOM REPLY & OWNER ACTION DOCK
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .background(Color.Black)
            .navigationBarsPadding()
            .padding(top = 8.dp, bottom = if (isOwner) 32.dp else 10.dp)
            .graphicsLayer { alpha = overlayAlpha },
        ) {
          if (!replyStatusNotice.isNullOrBlank()) {
            Text(
              text = replyStatusNotice,
              style = MaterialTheme.typography.labelSmall,
              color = MioColors.RoseAccent,
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
            )
          }

          if (isOwner) {
            // OWNER BOTTOM ACTION BAR (4 evenly aligned buttons: Activity, Send, Mention, More)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
              horizontalArrangement = Arrangement.SpaceEvenly,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              // 1. Activity
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                  .weight(1f)
                  .heightIn(min = 52.dp)
                  .clip(RoundedCornerShape(10.dp))
                  .clickable {
                    activityFilterTab = 0
                    showActivitySheet = true
                  }
                  .padding(vertical = 6.dp)
                  .testTag("story_owner_bottom_activity"),
              ) {
                Box(
                  modifier = Modifier.size(24.dp),
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    imageVector = Icons.Outlined.Visibility,
                    contentDescription = "Activity",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp),
                  )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                  text = "Activity",
                  style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                  ),
                  color = Color.White,
                  textAlign = TextAlign.Center,
                  maxLines = 1,
                  softWrap = false,
                )
              }

              // 2. Send
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                  .weight(1f)
                  .heightIn(min = 52.dp)
                  .clip(RoundedCornerShape(10.dp))
                  .clickable { showSendSheet = true }
                  .padding(vertical = 6.dp)
                  .testTag("story_owner_bottom_send"),
              ) {
                Box(
                  modifier = Modifier.size(24.dp),
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    painter = painterResource(id = R.drawable.ic_paper_plane),
                    contentDescription = "Send",
                    tint = Color.White,
                    modifier = Modifier.size(21.dp),
                  )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                  text = "Send",
                  style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                  ),
                  color = Color.White,
                  textAlign = TextAlign.Center,
                  maxLines = 1,
                  softWrap = false,
                )
              }

              // 3. Mention
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                  .weight(1f)
                  .heightIn(min = 52.dp)
                  .clip(RoundedCornerShape(10.dp))
                  .clickable { showMentionSheet = true }
                  .padding(vertical = 6.dp)
                  .testTag("story_owner_bottom_mention"),
              ) {
                Box(
                  modifier = Modifier.size(24.dp),
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    imageVector = Icons.Outlined.AlternateEmail,
                    contentDescription = "Mention",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp),
                  )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                  text = "Mention",
                  style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                  ),
                  color = Color.White,
                  textAlign = TextAlign.Center,
                  maxLines = 1,
                  softWrap = false,
                )
              }

              // 4. More
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                  .weight(1f)
                  .heightIn(min = 52.dp)
                  .clip(RoundedCornerShape(10.dp))
                  .clickable { showOptionsSheet = true }
                  .padding(vertical = 6.dp)
                  .testTag("story_owner_bottom_more"),
              ) {
                Box(
                  modifier = Modifier.size(24.dp),
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    imageVector = Icons.Outlined.MoreVert,
                    contentDescription = "More",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp),
                  )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                  text = "More",
                  style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                  ),
                  color = Color.White,
                  textAlign = TextAlign.Center,
                  maxLines = 1,
                  softWrap = false,
                )
              }
            }
          } else {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              // Message Input Pill (Modifier.weight(1f), 44dp height, CircleShape, 1dp border #4D4D4D, transparent fill, 16dp start padding, 14sp #E0E0E0 hint)
              Surface(
                shape = CircleShape,
                color = Color.Transparent,
                border = BorderStroke(1.dp, Color(0xFF4D4D4D)),
                modifier = Modifier
                  .weight(1f)
                  .height(44.dp),
              ) {
                Row(
                  modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 16.dp, end = 6.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart,
                  ) {
                    if (replyText.isEmpty()) {
                      Text(
                        text = "Send message",
                        style = MaterialTheme.typography.bodyMedium.copy(
                          fontSize = 14.sp,
                          color = Color(0xFFE0E0E0),
                        ),
                        maxLines = 1,
                      )
                    }
                    BasicTextField(
                      value = replyText,
                      onValueChange = { replyText = it.take(500) },
                      enabled = canReplyInChat,
                      textStyle = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 14.sp,
                        color = Color.White,
                      ),
                      cursorBrush = SolidColor(MioColors.RoseAccent),
                      singleLine = true,
                      keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                      keyboardActions = KeyboardActions(
                        onSend = {
                          val clean = replyText.trim()
                          if (clean.isNotEmpty()) {
                            onSendReply(currentStory, clean)
                            replyText = ""
                          }
                        }
                      ),
                      modifier = Modifier
                        .fillMaxWidth()
                        .testTag("story_reply_input"),
                    )
                  }

                  if (replyText.trim().isNotEmpty()) {
                    IconButton(
                      onClick = {
                        val clean = replyText.trim()
                        if (clean.isNotEmpty()) {
                          onSendReply(currentStory, clean)
                          replyText = ""
                        }
                      },
                      modifier = Modifier
                        .size(32.dp)
                        .testTag("story_reply_send_button"),
                    ) {
                      Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Send,
                        contentDescription = "Send",
                        tint = MioColors.RoseAccent,
                        modifier = Modifier.size(18.dp),
                      )
                    }
                  }
                }
              }

              Spacer(Modifier.width(10.dp))

              // Real-time Like indicator with spring heart
              val liked = currentStory.hasLiked(myUid)
              val displayLikesCount = currentStory.likes.size
              val heartScale by animateFloatAsState(
                targetValue = if (liked) 1.25f else 1.0f,
                animationSpec = spring(
                  dampingRatio = Spring.DampingRatioMediumBouncy,
                  stiffness = Spring.StiffnessLow,
                ),
                label = "heart_scale",
              )
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                  .height(44.dp)
                  .clip(CircleShape)
                  .clickable { onToggleLike(currentStory) }
                  .padding(horizontal = 6.dp)
                  .testTag("story_viewer_like_button"),
              ) {
                Icon(
                  imageVector = if (liked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                  contentDescription = if (liked) "Unlike story" else "Like story",
                  tint = if (liked) MioColors.RoseAccent else Color.White,
                  modifier = Modifier
                    .size(26.dp)
                    .graphicsLayer(scaleX = heartScale, scaleY = heartScale),
                )
                Text(
                  text = "$displayLikesCount",
                  style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                  ),
                  color = if (liked) MioColors.RoseAccent else Color.White,
                  modifier = Modifier.testTag("story_viewer_like_count"),
                )
              }

              Spacer(Modifier.width(8.dp))

              // Outlined white Paper Plane share icon (26dp)
              Box(
                modifier = Modifier
                  .size(44.dp)
                  .clip(CircleShape)
                  .clickable { showShareDialog = true }
                  .testTag("story_viewer_share_button"),
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  painter = painterResource(id = R.drawable.ic_paper_plane),
                  contentDescription = "Share story",
                  tint = Color.White,
                  modifier = Modifier.size(26.dp),
                )
              }
            }
          }
        }
      }

      // Local action feedback toast inside StoryViewerDialog
      localActionToast?.let { toastMsg ->
        Surface(
          shape = RoundedCornerShape(20.dp),
          color = Color.Black.copy(alpha = 0.85f),
          border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
          modifier = Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .padding(bottom = 112.dp, start = 24.dp, end = 24.dp)
            .testTag("story_viewer_local_toast"),
        ) {
          Text(
            text = toastMsg,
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
  }

  // Instagram-style Viewers & Likers Bottom Sheet for Story Owner
  if (showActivitySheet) {
    val activitySheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
      onDismissRequest = { showActivitySheet = false },
      sheetState = activitySheetState,
      containerColor = MioColors.CardSurface,
      contentColor = Color.White,
    ) {
      InstagramStoryViewersSheetContent(
        stories = group.stories,
        selectedIndex = safeIndex,
        allStoryViews = allStoryViews,
        allStoryViewRecords = allStoryViewRecords,
        resolvedPeople = resolvedActivityPeople,
        totalViewsCount = totalViewsCount,
        likesCount = activeLikerUids.size,
        selectedTab = activityFilterTab,
        onSelectTab = { activityFilterTab = it },
        onSelectSlide = { nextIdx ->
          storyProgress = 0f
          currentIndex = nextIdx
        },
        onClickShare = {
          showActivitySheet = false
          showShareDialog = true
        },
        onClickDelete = {
          showActivitySheet = false
          showDeleteConfirm = true
        },
        onClickPerson = { person ->
          showActivitySheet = false
          onObserveActiveStory(null)
          onDismiss()
          onOpenViewerProfile(person.uid, person.username, person.displayName)
        },
      )
    }
  }

  // Story Options Bottom Sheet (Instagram-style dark sheet with clock + upload age header, no Edit story / Highlight / Edit AI label)
  if (showOptionsSheet) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
      onDismissRequest = { showOptionsSheet = false },
      sheetState = sheetState,
      containerColor = MioColors.CardSurface,
      contentColor = Color.White,
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 8.dp)
          .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        if (isOwner) {
          // Top Header: Clock icon + story upload elapsed time (e.g. 5sec, 10sec, 1hr, 2hr)
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(12.dp))
              .background(Color.White.copy(alpha = 0.08f))
              .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Icon(
              imageVector = Icons.Outlined.Schedule,
              contentDescription = "Story uploaded time",
              tint = Color.White.copy(alpha = 0.85f),
              modifier = Modifier.size(20.dp),
            )
            Text(
              text = "Uploaded ${formatStoryElapsedAge(currentStory.createdAtMs)} ago",
              style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.Medium,
                color = Color.White,
              ),
            )
          }

          Spacer(Modifier.height(2.dp))

          // 1. Delete
          Surface(
            onClick = {
              showOptionsSheet = false
              showDeleteConfirm = true
            },
            shape = RoundedCornerShape(12.dp),
            color = Color.White.copy(alpha = 0.06f),
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .testTag("story_owner_menu_delete"),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = MioColors.DangerEmber)
              Text("Delete", color = MioColors.DangerEmber, fontWeight = FontWeight.SemiBold)
            }
          }

          // 2. Archive (On Device)
          Surface(
            onClick = {
              showOptionsSheet = false
              coroutineScope.launch {
                val saved = saveStoryImageLocally(
                  context = context,
                  imageUrl = currentStory.imageUrl,
                  storyId = currentStory.id,
                  archiveOnly = true,
                )
                localActionToast = if (saved) {
                  "Archived on device"
                } else {
                  "Unable to archive story right now"
                }
              }
            },
            shape = RoundedCornerShape(12.dp),
            color = Color.White.copy(alpha = 0.06f),
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .testTag("story_owner_menu_archive"),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(Icons.Outlined.Inventory2, contentDescription = null, tint = Color.White)
              Text("Archive (On Device)", color = Color.White, fontWeight = FontWeight.Normal)
            }
          }

          // 3. Save
          Surface(
            onClick = {
              showOptionsSheet = false
              coroutineScope.launch {
                val saved = saveStoryImageLocally(
                  context = context,
                  imageUrl = currentStory.imageUrl,
                  storyId = currentStory.id,
                  archiveOnly = false,
                )
                localActionToast = if (saved) {
                  "Saved to Pictures/Mio"
                } else {
                  "Unable to save story right now"
                }
              }
            },
            shape = RoundedCornerShape(12.dp),
            color = Color.White.copy(alpha = 0.06f),
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .testTag("story_owner_menu_save"),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(Icons.Outlined.FileDownload, contentDescription = null, tint = Color.White)
              Text("Save", color = Color.White, fontWeight = FontWeight.Normal)
            }
          }

          // 4. Share
          Surface(
            onClick = {
              showOptionsSheet = false
              showShareDialog = true
            },
            shape = RoundedCornerShape(12.dp),
            color = Color.White.copy(alpha = 0.06f),
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .testTag("story_owner_menu_share"),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(Icons.Outlined.Share, contentDescription = null, tint = Color.White)
              Text("Share", color = Color.White, fontWeight = FontWeight.Normal)
            }
          }

          // 5. Story settings
          Surface(
            onClick = {
              showOptionsSheet = false
              showSettingsModal = true
            },
            shape = RoundedCornerShape(12.dp),
            color = Color.White.copy(alpha = 0.06f),
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .testTag("story_owner_menu_settings"),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(Icons.Outlined.Settings, contentDescription = null, tint = Color.White)
              Text("Story settings", color = Color.White, fontWeight = FontWeight.Normal)
            }
          }

          // 6. Turn off commenting / Turn on commenting
          Surface(
            onClick = {
              isCommentingDisabled = !isCommentingDisabled
              showOptionsSheet = false
              localActionToast = if (isCommentingDisabled) {
                "Commenting turned off"
              } else {
                "Commenting turned on"
              }
            },
            shape = RoundedCornerShape(12.dp),
            color = Color.White.copy(alpha = 0.06f),
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .testTag("story_owner_menu_comment"),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(
                imageVector = if (isCommentingDisabled) {
                  Icons.Outlined.ChatBubbleOutline
                } else {
                  Icons.Outlined.SpeakerNotesOff
                },
                contentDescription = null,
                tint = Color.White,
              )
              Text(
                text = if (isCommentingDisabled) "Turn on commenting" else "Turn off commenting",
                color = Color.White,
                fontWeight = FontWeight.Normal,
              )
            }
          }
        } else {
          // Viewer options (Report, Mute)
          Surface(
            onClick = { showOptionsSheet = false },
            shape = RoundedCornerShape(12.dp),
            color = Color.White.copy(alpha = 0.06f),
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(Icons.Outlined.Flag, contentDescription = null, tint = MioColors.DangerEmber)
              Text("Report story", color = MioColors.DangerEmber, fontWeight = FontWeight.SemiBold)
            }
          }

          Surface(
            onClick = { showOptionsSheet = false },
            shape = RoundedCornerShape(12.dp),
            color = Color.White.copy(alpha = 0.06f),
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(Icons.Outlined.VolumeOff, contentDescription = null, tint = Color.White)
              Text("Mute stories from @${group.ownerUsername}", color = Color.White, fontWeight = FontWeight.Normal)
            }
          }
        }
        Spacer(Modifier.height(8.dp))
      }
    }
  }

  // Send Recipient Picker Bottom Sheet (backed by real accepted chats)
  if (showSendSheet) {
    val sendSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val acceptedChats = remember(allChats) {
      allChats.filter { it.status == ChatRequestStatus.ACCEPTED && !it.isBlockedAny }
    }
    ModalBottomSheet(
      onDismissRequest = { showSendSheet = false },
      sheetState = sendSheetState,
      containerColor = MioColors.CardSurface,
      contentColor = Color.White,
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(20.dp)
          .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(
          text = "Send Story to Chat",
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, color = Color.White),
        )
        if (acceptedChats.isEmpty()) {
          Text(
            text = "No active chats yet. Connect with someone first to send them your story.",
            style = MaterialTheme.typography.bodySmall.copy(color = MioColors.MutedText),
          )
        } else {
          val activeTarget = acceptedChats.firstOrNull { it.chatId == selectedSendChatId } ?: acceptedChats.first()
          acceptedChats.forEach { chat ->
            val isSelected = chat.chatId == activeTarget.chatId
            Surface(
              onClick = { selectedSendChatId = chat.chatId },
              shape = RoundedCornerShape(12.dp),
              color = if (isSelected) MioColors.RoseAccent.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.06f),
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(chat.partnerDisplayName, color = Color.White, fontWeight = FontWeight.SemiBold)
                  Text(
                    text = "@${chat.partnerUsername}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MioColors.MutedText,
                  )
                }
                if (isSelected) {
                  Icon(Icons.Outlined.Visibility, contentDescription = null, tint = MioColors.RoseAccent)
                }
              }
            }
          }
          Button(
            onClick = {
              showSendSheet = false
              onSendReply(currentStory, "Sent story to @${activeTarget.partnerUsername}")
            },
            colors = ButtonDefaults.buttonColors(containerColor = MioColors.RoseAccent),
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp),
          ) {
            Text("Send Now", color = MioColors.PureBlack, fontWeight = FontWeight.Bold)
          }
        }
      }
    }
  }

  // Mention User Flow Sheet
  if (showMentionSheet) {
    val mentionSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
      onDismissRequest = { showMentionSheet = false },
      sheetState = mentionSheetState,
      containerColor = MioColors.CardSurface,
      contentColor = Color.White,
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(20.dp)
          .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(
          text = "Mention in Story",
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, color = Color.White),
        )
        Text(
          text = "Enter an exact username to notify them in chat.",
          style = MaterialTheme.typography.bodySmall.copy(color = MioColors.MutedText),
        )
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
            .padding(16.dp),
        ) {
          if (mentionInput.isEmpty()) {
            Text(
              text = "@username",
              style = MaterialTheme.typography.bodyMedium.copy(color = MioColors.MutedText),
            )
          }
          BasicTextField(
            value = mentionInput,
            onValueChange = { mentionInput = it.take(32) },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = Color.White),
            cursorBrush = SolidColor(MioColors.RoseAccent),
            modifier = Modifier.fillMaxWidth(),
          )
        }
        Button(
          onClick = {
            val cleaned = mentionInput.trim()
            if (cleaned.isNotEmpty()) {
              showMentionSheet = false
              onSendReply(currentStory, "Mentioned $cleaned in story")
            }
          },
          enabled = mentionInput.trim().isNotEmpty(),
          colors = ButtonDefaults.buttonColors(containerColor = MioColors.RoseAccent),
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
        ) {
          Text("Post Mention", color = MioColors.PureBlack, fontWeight = FontWeight.Bold)
        }
      }
    }
  }

  // Story Settings Modal Dialog (placeholder until full story settings screen is built)
  if (showSettingsModal) {
    AlertDialog(
      onDismissRequest = { showSettingsModal = false },
      containerColor = MioColors.CardSurface,
      title = {
        Text(MioCopy.STORY_SETTINGS_TITLE, style = MaterialTheme.typography.titleLarge, color = Color.White)
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "Story privacy, reply controls, and device archive preferences will appear here in an upcoming update.",
            color = MioColors.MutedText,
          )
        }
      },
      confirmButton = {
        Button(
          onClick = { showSettingsModal = false },
          colors = ButtonDefaults.buttonColors(containerColor = MioColors.RoseAccent),
        ) {
          Text("Done", color = MioColors.PureBlack, fontWeight = FontWeight.Bold)
        }
      },
    )
  }

  // Forward / Share Story Bottom Sheet
  if (showShareDialog) {
    val shareSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
      onDismissRequest = { showShareDialog = false },
      sheetState = shareSheetState,
      containerColor = MioColors.CardSurface,
      contentColor = Color.White,
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 8.dp)
          .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = "Share Story",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = Color.White,
          modifier = Modifier.padding(bottom = 8.dp),
        )
        Surface(
          onClick = {
            showShareDialog = false
            onSendReply(currentStory, "Shared a story from @${group.ownerUsername}")
          },
          shape = RoundedCornerShape(12.dp),
          color = Color.White.copy(alpha = 0.06f),
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = null, tint = MioColors.RoseAccent)
            Text("Forward to partner in chat", color = Color.White, fontWeight = FontWeight.SemiBold)
          }
        }
        Spacer(Modifier.height(8.dp))
      }
    }
  }

  // Delete Confirmation Dialog
  if (showDeleteConfirm) {
    AlertDialog(
      onDismissRequest = { showDeleteConfirm = false },
      containerColor = MioColors.CardSurface,
      title = {
        Text(
          text = MioCopy.STORY_DELETE_TITLE,
          style = MaterialTheme.typography.titleLarge,
          color = MioColors.PrimaryText,
        )
      },
      text = {
        Text(
          text = MioCopy.STORY_DELETE_BODY,
          style = MaterialTheme.typography.bodyMedium,
          color = MioColors.MutedText,
        )
      },
      confirmButton = {
        Button(
          onClick = {
            showDeleteConfirm = false
            onDeleteStory(currentStory)
            if (group.stories.size <= 1) {
              onDismiss()
            }
          },
          colors = ButtonDefaults.buttonColors(containerColor = MioColors.DangerEmber),
          modifier = Modifier
            .heightIn(min = MioSpacing.minTouchTarget)
            .testTag("confirm_delete_story_button"),
        ) {
          Text(MioCopy.STORY_DELETE_CONFIRM, color = MioColors.PureBlack, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(
          onClick = { showDeleteConfirm = false },
          modifier = Modifier.heightIn(min = MioSpacing.minTouchTarget),
        ) {
          Text("Cancel", color = MioColors.MutedText)
        }
      },
    )
  }
}

/**
 * Extracts top and bottom muted colors from a bitmap for adaptive gradient backdrops.
 */
private fun extractMutedGradient(bitmap: Bitmap): Pair<Color, Color> {
  return runCatching {
    val sampleBmp = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O && bitmap.config == Bitmap.Config.HARDWARE) {
      bitmap.copy(Bitmap.Config.ARGB_8888, false)
    } else {
      bitmap
    }
    val w = sampleBmp.width
    val h = sampleBmp.height

    // Sample top ~15% rows
    var rTop = 0L; var gTop = 0L; var bTop = 0L; var countTop = 0
    val topBound = (h * 0.15f).toInt().coerceIn(1, h)
    for (y in 0 until topBound) {
      for (x in 0 until w step 2) {
        val pixel = sampleBmp.getPixel(x, y)
        rTop += android.graphics.Color.red(pixel)
        gTop += android.graphics.Color.green(pixel)
        bTop += android.graphics.Color.blue(pixel)
        countTop++
      }
    }

    // Sample bottom ~15% rows
    var rBot = 0L; var gBot = 0L; var bBot = 0L; var countBot = 0
    val botStart = (h * 0.85f).toInt().coerceIn(0, h - 1)
    for (y in botStart until h) {
      for (x in 0 until w step 2) {
        val pixel = sampleBmp.getPixel(x, y)
        rBot += android.graphics.Color.red(pixel)
        gBot += android.graphics.Color.green(pixel)
        bBot += android.graphics.Color.blue(pixel)
        countBot++
      }
    }

    val avgTopR = if (countTop > 0) (rTop / countTop).toInt() else 28
    val avgTopG = if (countTop > 0) (gTop / countTop).toInt() else 18
    val avgTopB = if (countTop > 0) (bTop / countTop).toInt() else 30

    val avgBotR = if (countBot > 0) (rBot / countBot).toInt() else 18
    val avgBotG = if (countBot > 0) (gBot / countBot).toInt() else 12
    val avgBotB = if (countBot > 0) (bBot / countBot).toInt() else 20

    // Mute and deepen slightly for high contrast text readability
    val topColor = Color(
      red = (avgTopR * 0.75f).toInt().coerceIn(12, 220),
      green = (avgTopG * 0.75f).toInt().coerceIn(12, 220),
      blue = (avgTopB * 0.75f).toInt().coerceIn(12, 220),
    )
    val botColor = Color(
      red = (avgBotR * 0.65f).toInt().coerceIn(8, 200),
      green = (avgBotG * 0.65f).toInt().coerceIn(8, 200),
      blue = (avgBotB * 0.65f).toInt().coerceIn(8, 200),
    )
    Pair(topColor, botColor)
  }.getOrElse {
    Pair(Color(0xFF1E1424), Color(0xFF0C070F))
  }
}

@Composable
private fun InstagramStoryViewersSheetContent(
  stories: List<StoryItem>,
  selectedIndex: Int,
  allStoryViews: Map<String, Set<String>>,
  allStoryViewRecords: Map<String, List<StoryViewRecord>>,
  resolvedPeople: List<StoryActivityPerson>,
  totalViewsCount: Int,
  likesCount: Int,
  selectedTab: Int,
  onSelectTab: (Int) -> Unit,
  onSelectSlide: (Int) -> Unit,
  onClickShare: () -> Unit,
  onClickDelete: () -> Unit,
  onClickPerson: (StoryActivityPerson) -> Unit,
) {
  val currentStory = stories.getOrNull(selectedIndex) ?: return
  val filteredPeople = if (selectedTab == 1) {
    resolvedPeople.filter { it.hasLiked }
  } else {
    resolvedPeople
  }

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .navigationBarsPadding(),
  ) {
    // Top Instagram-style Story Slide Strip (lets owner switch between their active slides right inside Viewers sheet)
    LazyRow(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 6.dp),
      horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
    ) {
      itemsIndexed(stories, key = { _, item -> "thumb_${item.id}" }) { idx, slide ->
        val isSelected = idx == selectedIndex
        val slideViewCount = (
          allStoryViewRecords[slide.id].orEmpty().map { it.viewerUid } +
            allStoryViews[slide.id].orEmpty() +
            slide.likes.filter { it != slide.ownerUid }
          ).filter { it.isNotBlank() && it != slide.ownerUid }.distinct().size

        Box(
          modifier = Modifier
            .size(width = if (isSelected) 54.dp else 46.dp, height = if (isSelected) 84.dp else 74.dp)
            .clip(RoundedCornerShape(10.dp))
            .border(
              width = if (isSelected) 2.dp else 1.dp,
              color = if (isSelected) Color.White else Color.White.copy(alpha = 0.25f),
              shape = RoundedCornerShape(10.dp),
            )
            .clickable { onSelectSlide(idx) }
            .testTag("story_activity_slide_thumb_$idx"),
        ) {
          val thumbRequest = rememberCachedThumbnailRequest(
            url = slide.imageUrl,
            widthDp = 54.dp,
            heightDp = 84.dp,
          )
          AsyncImage(
            model = thumbRequest,
            contentDescription = "Story ${idx + 1}",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .align(Alignment.BottomCenter)
              .background(
                Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)))
              )
              .padding(vertical = 3.dp),
            contentAlignment = Alignment.Center,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
              Icon(
                imageVector = Icons.Outlined.Visibility,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(10.dp),
              )
              Text(
                text = "$slideViewCount",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                color = Color.White,
              )
            }
          }
        }
      }
    }

    Spacer(Modifier.height(6.dp))

    // Instagram Viewers & Likes Header Bar: [Eye + count]  [Heart + count]  ...  [Share] [Delete]
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp),
      ) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable { onSelectTab(0) }
            .padding(horizontal = 6.dp, vertical = 6.dp)
            .testTag("story_activity_tab_all"),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector = Icons.Outlined.Visibility,
              contentDescription = "All viewers",
              tint = if (selectedTab == 0) Color.White else MioColors.MutedText,
              modifier = Modifier.size(20.dp),
            )
            Text(
              text = "$totalViewsCount",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
              color = if (selectedTab == 0) Color.White else MioColors.MutedText,
            )
          }
          Spacer(Modifier.height(4.dp))
          Box(
            modifier = Modifier
              .width(36.dp)
              .height(2.dp)
              .background(if (selectedTab == 0) Color.White else Color.Transparent),
          )
        }

        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable { onSelectTab(1) }
            .padding(horizontal = 6.dp, vertical = 6.dp)
            .testTag("story_activity_tab_likes"),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector = if (likesCount > 0) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
              contentDescription = "Story likes",
              tint = when {
                selectedTab == 1 -> Color(0xFFE0245E)
                likesCount > 0 -> Color(0xFFE0245E)
                else -> MioColors.MutedText
              },
              modifier = Modifier.size(19.dp),
            )
            Text(
              text = "$likesCount",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
              color = if (selectedTab == 1) Color.White else MioColors.MutedText,
            )
          }
          Spacer(Modifier.height(4.dp))
          Box(
            modifier = Modifier
              .width(36.dp)
              .height(2.dp)
              .background(if (selectedTab == 1) Color(0xFFE0245E) else Color.Transparent),
          )
        }
      }

      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        IconButton(
          onClick = onClickShare,
          modifier = Modifier.size(44.dp),
        ) {
          Icon(
            painter = painterResource(id = R.drawable.ic_paper_plane),
            contentDescription = "Share story",
            tint = Color.White,
            modifier = Modifier.size(20.dp),
          )
        }
        IconButton(
          onClick = onClickDelete,
          modifier = Modifier
            .size(44.dp)
            .testTag("story_activity_delete_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.DeleteOutline,
            contentDescription = "Delete story",
            tint = MioColors.DangerEmber,
            modifier = Modifier.size(21.dp),
          )
        }
      }
    }

    HorizontalDivider(color = MioColors.SubtleBorder, thickness = 0.5.dp)

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 10.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = if (selectedTab == 1) {
          if (likesCount == 1) "1 like" else "$likesCount likes"
        } else {
          if (totalViewsCount == 1) "Viewers (1)" else "Viewers ($totalViewsCount)"
        },
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        color = Color.White,
      )
      Text(
        text = formatRemainingHours(currentStory.expiresAtMs),
        style = MaterialTheme.typography.labelSmall,
        color = MioColors.MutedText,
      )
    }

    if (filteredPeople.isEmpty()) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = if (selectedTab == 1) Icons.Outlined.FavoriteBorder else Icons.Outlined.Visibility,
          contentDescription = null,
          tint = MioColors.MutedText,
          modifier = Modifier.size(30.dp),
        )
        Text(
          text = if (selectedTab == 1) "No likes yet" else "No viewers yet",
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
          color = Color.White,
        )
        Text(
          text = if (selectedTab == 1) {
            "When someone taps the heart on this story, they will appear here."
          } else {
            "When your partners view or like this story, they will appear here."
          },
          style = MaterialTheme.typography.bodySmall,
          color = MioColors.MutedText,
          textAlign = TextAlign.Center,
        )
      }
    } else {
      LazyColumn(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 320.dp)
          .padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        items(filteredPeople, key = { "story_viewer_${selectedTab}_${it.uid}" }) { person ->
          StoryActivityPersonRow(
            person = person,
            showHeartBadge = person.hasLiked,
            onClick = { onClickPerson(person) },
          )
        }
      }
    }
    Spacer(Modifier.height(12.dp))
  }
}

private data class StoryActivityPerson(
  val uid: String,
  val displayName: String,
  val username: String,
  val avatarUrl: String,
  val viewedAtMs: Long,
  val hasLiked: Boolean,
)

@Composable
private fun StoryActivityPersonRow(
  person: StoryActivityPerson,
  showHeartBadge: Boolean,
  onClick: () -> Unit = {},
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = 56.dp)
      .clip(RoundedCornerShape(12.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 8.dp, vertical = 8.dp)
      .testTag("story_viewer_row_${person.uid}"),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      modifier = Modifier.weight(1f),
    ) {
      // Instagram-style 44dp circular avatar with crimson heart badge pinned at bottom-end if liked
      Box(
        modifier = Modifier.size(46.dp),
        contentAlignment = Alignment.Center,
      ) {
        StoryAvatarCircle(
          avatarUrl = person.avatarUrl,
          contentDescription = person.displayName,
          size = 44.dp,
        )
        if (showHeartBadge) {
          Box(
            modifier = Modifier
              .align(Alignment.BottomEnd)
              .size(19.dp)
              .clip(CircleShape)
              .background(Color(0xFFE0245E))
              .border(1.5.dp, MioColors.CardSurface, CircleShape),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Filled.Favorite,
              contentDescription = "Liked",
              tint = Color.White,
              modifier = Modifier.size(10.dp),
            )
          }
        }
      }
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = person.displayName,
          style = MaterialTheme.typography.bodyMedium.copy(
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
          ),
          color = Color.White,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = if (person.viewedAtMs > 0L) {
            "@${person.username} · ${formatRelativeAge(person.viewedAtMs)}"
          } else {
            "@${person.username}"
          },
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
          color = MioColors.MutedText,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
    if (showHeartBadge) {
      Icon(
        imageVector = Icons.Filled.Favorite,
        contentDescription = "Liked story",
        tint = Color(0xFFE0245E),
        modifier = Modifier
          .padding(end = 4.dp)
          .size(16.dp),
      )
    }
  }
}

/**
 * Formats timestamp to compact relative format like "9h", "3h", "15m", or "now".
 */
private fun formatRelativeAge(createdAtMs: Long): String {
  if (createdAtMs <= 0L) return "now"
  val diff = (System.currentTimeMillis() - createdAtMs).coerceAtLeast(0L)
  val mins = diff / 60_000L
  val hours = diff / 3_600_000L
  val days = diff / 86_400_000L
  return when {
    mins < 1L -> "now"
    mins < 60L -> "${mins}m"
    hours < 24L -> "${hours}h"
    else -> "${days}d"
  }
}

private fun formatRemainingHours(expiresAtMs: Long): String {
  if (expiresAtMs <= 0L) return "24h"
  val remaining = (expiresAtMs - System.currentTimeMillis()).coerceAtLeast(0L)
  val hours = remaining / 3_600_000L
  val mins = remaining / 60_000L
  return when {
    hours >= 1L -> "${hours}h left"
    mins >= 1L -> "${mins}m left"
    else -> "expiring"
  }
}

private fun formatStoryElapsedAge(createdAtMs: Long): String {
  if (createdAtMs <= 0L) return "5sec"
  val diffSecs = ((System.currentTimeMillis() - createdAtMs) / 1000L).coerceAtLeast(1L)
  return when {
    diffSecs < 60L -> "${diffSecs}sec"
    diffSecs < 3600L -> "${diffSecs / 60L}m"
    diffSecs < 86400L -> "${diffSecs / 3600L}hr"
    else -> "${diffSecs / 86400L}d"
  }
}

private suspend fun saveStoryImageLocally(
  context: android.content.Context,
  imageUrl: String,
  storyId: String,
  archiveOnly: Boolean,
): Boolean = withContext(Dispatchers.IO) {
  if (imageUrl.isBlank()) return@withContext false
  runCatching {
    val request = ImageRequest.Builder(context)
      .data(imageUrl)
      .allowHardware(false)
      .build()
    val result = context.imageLoader.execute(request)
    val drawable = result.drawable as? BitmapDrawable ?: return@runCatching false
    val bitmap = drawable.bitmap

    val safeId = storyId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").ifBlank { "story" }
    if (archiveOnly) {
      val archiveDir = File(context.filesDir, "story_archive").apply {
        if (!exists()) mkdirs()
      }
      val outFile = File(archiveDir, "archive_${safeId}_${System.currentTimeMillis()}.jpg")
      FileOutputStream(outFile).use { out ->
        bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
        out.flush()
      }
      true
    } else {
      val tempFile = File.createTempFile("mio_save_", ".jpg", context.cacheDir)
      try {
        FileOutputStream(tempFile).use { out ->
          bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
          out.flush()
        }
        StoryGallerySaver.saveStoryToGallery(
          context = context,
          sourceFile = tempFile,
          baseName = "mio_story_$safeId",
          mimeType = "image/jpeg",
        ).isSuccess
      } finally {
        tempFile.delete()
      }
    }
  }.getOrDefault(false)
}

