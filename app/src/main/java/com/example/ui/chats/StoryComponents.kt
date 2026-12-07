package com.example.ui.chats

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.R
import com.example.core.config.MioCopy
import com.example.core.media.ImageUploadStage
import com.example.core.media.WebpImageCompressor
import com.example.data.model.OwnerStoryGroup
import com.example.data.model.StoryItem
import com.example.ui.theme.MioColors
import com.example.ui.theme.MioGradients
import com.example.ui.theme.MioRadii
import com.example.ui.theme.MioSpacing

/**
 * Story "+" button styled with a white dashed/broken ring around the "+" icon,
 * matching the broken-circle reference design.
 */
@Composable
fun DashedAddStoryButton(
  uploadStage: ImageUploadStage,
  onClick: () -> Unit,
) {
  val isBusy = uploadStage != ImageUploadStage.IDLE
  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    modifier = Modifier
      .clickable(enabled = !isBusy, onClick = onClick)
      .testTag("add_story_dashed_button"),
  ) {
    Box(
      modifier = Modifier
        .size(56.dp)
        .clip(CircleShape)
        .background(MioColors.PureBlack.copy(alpha = 0.45f)),
      contentAlignment = Alignment.Center,
    ) {
      Canvas(modifier = Modifier.fillMaxSize().padding(3.dp)) {
        val strokeWidth = 1.8.dp.toPx()
        val dashLength = 4.dp.toPx()
        val gapLength = 3.5.dp.toPx()
        drawCircle(
          color = Color.White.copy(alpha = 0.9f),
          style = Stroke(
            width = strokeWidth,
            cap = StrokeCap.Round,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(dashLength, gapLength), 0f),
          ),
        )
      }
      if (isBusy) {
        CircularProgressIndicator(
          color = MioColors.RoseAccent,
          strokeWidth = 2.dp,
          modifier = Modifier.size(22.dp),
        )
      } else {
        Icon(
          imageVector = Icons.Outlined.Add,
          contentDescription = MioCopy.STORY_ADD_LABEL,
          tint = Color.White,
          modifier = Modifier.size(24.dp),
        )
      }
    }
    Spacer(Modifier.height(6.dp))
    Text(
      text = when (uploadStage) {
        ImageUploadStage.COMPRESSING -> MioCopy.IMAGE_STATUS_COMPRESSING
        ImageUploadStage.UPLOADING -> MioCopy.IMAGE_STATUS_UPLOADING
        ImageUploadStage.IDLE -> MioCopy.STORY_ADD_LABEL
      },
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
      color = MioColors.PrimaryText,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      textAlign = TextAlign.Center,
      modifier = Modifier.widthIn(max = 68.dp),
    )
  }
}

/**
 * Active story avatar ring displayed in the top story strip.
 */
@Composable
fun StoryOwnerAvatarItem(
  group: OwnerStoryGroup,
  isOwn: Boolean,
  onClick: () -> Unit,
) {
  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    modifier = Modifier
      .clickable(onClick = onClick)
      .testTag("story_avatar_${group.ownerUid}"),
  ) {
    Box(
      modifier = Modifier
        .size(56.dp)
        .border(
          width = 2.dp,
          brush = MioGradients.sendButton,
          shape = CircleShape,
        )
        .padding(4.dp)
        .clip(CircleShape)
        .background(MioColors.PureBlack),
      contentAlignment = Alignment.Center,
    ) {
      if (group.ownerAvatarUrl.isNotBlank()) {
        AsyncImage(
          model = group.ownerAvatarUrl,
          contentDescription = group.ownerDisplayName,
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize().clip(CircleShape),
        )
      } else {
        Icon(
          painter = painterResource(id = R.drawable.ic_chat_avatar),
          contentDescription = group.ownerDisplayName,
          tint = Color.White,
          modifier = Modifier.size(26.dp),
        )
      }
    }
    Spacer(Modifier.height(6.dp))
    Text(
      text = if (isOwn) MioCopy.STORY_YOUR_STORY_LABEL else "@${group.ownerUsername}",
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
      color = MioColors.PrimaryText,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      textAlign = TextAlign.Center,
      modifier = Modifier.widthIn(max = 68.dp),
    )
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
            CircularProgressIndicator(color = MioColors.RoseAccent, modifier = Modifier.size(28.dp))
          }
        }
        if (saveToGalleryDefault) {
          Text(
            text = MioCopy.STORY_SAVE_GALLERY_NOTE,
            style = MaterialTheme.typography.labelSmall,
            color = MioColors.MutedText,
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
 * Full-screen Story Viewer with segmented progress bars, Firestore-backed real like button + count,
 * owner delete button with confirmation, and direct 1-on-1 chat reply bar.
 */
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
  var replyText by rememberSaveable(currentStory.id) { mutableStateOf("") }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(
      usePlatformDefaultWidth = false,
      decorFitsSystemWindows = false,
    ),
  ) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(MioColors.PureBlack)
        .statusBarsPadding()
        .navigationBarsPadding()
        .imePadding(),
    ) {
      // Main full-bleed photo
      AsyncImage(
        model = currentStory.imageUrl,
        contentDescription = "${group.ownerDisplayName}'s story",
        contentScale = ContentScale.Fit,
        modifier = Modifier
          .fillMaxSize()
          .testTag("story_viewer_image"),
      )

      // Left / Right tap navigation zones (only cover center area so header & footer stay interactive)
      Row(
        modifier = Modifier
          .fillMaxSize()
          .padding(top = 84.dp, bottom = 92.dp),
      ) {
        Box(
          modifier = Modifier
            .weight(1f)
            .fillMaxSize()
            .clickable {
              if (safeIndex > 0) currentIndex = safeIndex - 1
            },
        )
        Box(
          modifier = Modifier
            .weight(1f)
            .fillMaxSize()
            .clickable {
              if (safeIndex < group.stories.lastIndex) currentIndex = safeIndex + 1
              else onDismiss()
            },
        )
      }

      // Top overlay: segmented progress + owner metadata + delete (owner only) + close
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .align(Alignment.TopCenter)
          .background(MioColors.PureBlack.copy(alpha = 0.55f))
          .padding(horizontal = MioSpacing.md, vertical = MioSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(MioSpacing.xs),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          group.stories.forEachIndexed { idx, _ ->
            Box(
              modifier = Modifier
                .weight(1f)
                .height(3.dp)
                .clip(RoundedCornerShape(MioRadii.pill))
                .background(
                  if (idx <= safeIndex) Color.White else Color.White.copy(alpha = 0.28f)
                ),
            )
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MioSpacing.xs),
            modifier = Modifier.weight(1f),
          ) {
            Box(
              modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(MioColors.CardSurface),
              contentAlignment = Alignment.Center,
            ) {
              if (group.ownerAvatarUrl.isNotBlank()) {
                AsyncImage(
                  model = group.ownerAvatarUrl,
                  contentDescription = null,
                  contentScale = ContentScale.Crop,
                  modifier = Modifier.fillMaxSize().clip(CircleShape),
                )
              } else {
                Icon(
                  painter = painterResource(id = R.drawable.ic_chat_avatar),
                  contentDescription = null,
                  tint = Color.White,
                  modifier = Modifier.size(20.dp),
                )
              }
            }
            Column {
              Text(
                text = if (isOwner) MioCopy.STORY_YOUR_STORY_LABEL else group.ownerDisplayName,
                style = MaterialTheme.typography.titleSmall,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = "@${group.ownerUsername} · ${formatStoryAge(currentStory.createdAtMs)}",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.78f),
                maxLines = 1,
              )
            }
          }

          Row(verticalAlignment = Alignment.CenterVertically) {
            if (isOwner) {
              IconButton(
                onClick = { showDeleteConfirm = true },
                modifier = Modifier
                  .size(44.dp)
                  .testTag("story_viewer_delete_button"),
              ) {
                Icon(
                  imageVector = Icons.Outlined.DeleteOutline,
                  contentDescription = MioCopy.STORY_DELETE_CONFIRM,
                  tint = MioColors.DangerEmber,
                )
              }
            }
            IconButton(
              onClick = onDismiss,
              modifier = Modifier
                .size(44.dp)
                .testTag("story_viewer_close_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = "Close story",
                tint = Color.White,
              )
            }
          }
        }
      }

      // Bottom overlay: real like toggle + reply bar to 1-on-1 chat
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .align(Alignment.BottomCenter)
          .background(MioColors.PureBlack.copy(alpha = 0.72f))
          .padding(horizontal = MioSpacing.md, vertical = MioSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(MioSpacing.xs),
      ) {
        if (!replyStatusNotice.isNullOrBlank()) {
          Text(
            text = replyStatusNotice,
            style = MaterialTheme.typography.labelSmall,
            color = MioColors.RoseAccent,
          )
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(MioSpacing.sm),
        ) {
          if (!isOwner) {
            Surface(
              shape = RoundedCornerShape(MioRadii.pill),
              color = MioColors.ComposerPillFill,
              border = BorderStroke(1.dp, MioColors.ComposerPillBorder),
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                  if (replyText.isEmpty()) {
                    Text(
                      text = if (canReplyInChat) MioCopy.STORY_REPLY_HINT else MioCopy.STORY_REPLY_UNAVAILABLE,
                      style = MaterialTheme.typography.bodyMedium,
                      color = MioColors.MutedText,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  BasicTextField(
                    value = replyText,
                    onValueChange = { if (canReplyInChat) replyText = it.take(500) },
                    enabled = canReplyInChat,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = Color.White),
                    cursorBrush = SolidColor(MioColors.RoseAccent),
                    maxLines = 2,
                    modifier = Modifier
                      .fillMaxWidth()
                      .testTag("story_reply_input"),
                  )
                }

                if (canReplyInChat && replyText.trim().isNotEmpty()) {
                  IconButton(
                    onClick = {
                      val clean = replyText.trim()
                      if (clean.isNotEmpty()) {
                        onSendReply(currentStory, clean)
                        replyText = ""
                      }
                    },
                    modifier = Modifier
                      .size(36.dp)
                      .testTag("story_reply_send_button"),
                  ) {
                    Icon(
                      imageVector = Icons.AutoMirrored.Outlined.Send,
                      contentDescription = "Send story reply",
                      tint = MioColors.RoseAccent,
                      modifier = Modifier.size(18.dp),
                    )
                  }
                }
              }
            }
          } else {
            Text(
              text = formatRemainingWindow(currentStory.expiresAtMs),
              style = MaterialTheme.typography.labelMedium,
              color = MioColors.MutedText,
              modifier = Modifier.weight(1f),
            )
          }

          val liked = currentStory.hasLiked(myUid)
          Surface(
            shape = RoundedCornerShape(MioRadii.pill),
            color = MioColors.CardSurface,
            border = BorderStroke(1.dp, if (liked) MioColors.RoseAccent else MioColors.SubtleBorder),
            modifier = Modifier
              .heightIn(min = 48.dp)
              .clip(RoundedCornerShape(MioRadii.pill))
              .clickable { onToggleLike(currentStory) }
              .testTag("story_viewer_like_button"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector = if (liked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                contentDescription = if (liked) "Unlike story" else "Like story",
                tint = if (liked) MioColors.RoseAccent else Color.White,
                modifier = Modifier.size(20.dp),
              )
              Text(
                text = currentStory.likeCount.toString(),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = if (liked) MioColors.RoseAccent else Color.White,
                modifier = Modifier.testTag("story_viewer_like_count"),
              )
            }
          }
        }
      }
    }
  }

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

private fun formatStoryAge(createdAtMs: Long): String {
  if (createdAtMs <= 0L) return "Just now"
  val diff = (System.currentTimeMillis() - createdAtMs).coerceAtLeast(0L)
  return when {
    diff < 60_000L -> "Just now"
    diff < 3_600_000L -> "${diff / 60_000L}m ago"
    else -> "${diff / 3_600_000L}h ago"
  }
}

private fun formatRemainingWindow(expiresAtMs: Long): String {
  val rem = (expiresAtMs - System.currentTimeMillis()).coerceAtLeast(0L)
  val hours = rem / 3_600_000L
  return if (hours >= 1L) "${hours}h left" else "${(rem / 60_000L).coerceAtLeast(1L)}m left"
}
