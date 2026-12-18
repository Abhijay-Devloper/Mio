package com.example.ui.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Schedule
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.config.MioCopy
import com.example.data.model.FriendConnectionStatus
import com.example.data.model.MomentItem
import com.example.data.model.UiState
import com.example.ui.components.ImageCardData
import com.example.ui.components.LocalMomentOverlayController
import com.example.ui.components.MioErrorState
import com.example.ui.components.MioLoadingState
import com.example.ui.components.ProfileCardBannerBackground
import com.example.ui.components.ProfileCardCircularAvatar
import com.example.ui.components.WigglingCards
import com.example.ui.settings.MomentViewerDialog
import com.example.ui.theme.MioColors
import com.example.ui.theme.MioRadii
import com.example.ui.theme.MioSpacing
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun OtherUserProfileScreen(
  uiState: OtherUserProfileUiState,
  isSelfProfile: Boolean,
  contentPadding: PaddingValues,
  onBack: () -> Unit,
  onAddFriend: () -> Unit,
  onCancelRequest: () -> Unit,
  onAcceptRequest: () -> Unit,
  onRemoveFriend: () -> Unit,
  onUnblockUser: () -> Unit,
  onOpenChat: (String) -> Unit,
  onRetryProfile: () -> Unit,
  onRetryMoments: () -> Unit,
  onDismissActionError: () -> Unit,
) {
  var selectedMoment by remember { mutableStateOf<MomentItem?>(null) }
  var showCancelRequestConfirm by rememberSaveable { mutableStateOf(false) }
  var showFriendOptionsDialog by rememberSaveable { mutableStateOf(false) }
  var showRemoveFriendConfirm by rememberSaveable { mutableStateOf(false) }
  var showUnblockConfirm by rememberSaveable { mutableStateOf(false) }
  val nowMs by androidx.compose.runtime.produceState(initialValue = System.currentTimeMillis()) {
    while (true) {
      kotlinx.coroutines.delay(60_000L)
      value = System.currentTimeMillis()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(MioColors.PureBlack),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    // Top App Bar: Back button on the left + clean Profile title (no settings gear)
    Surface(
      color = MioColors.PureBlack,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier
          .statusBarsPadding()
          .widthIn(max = 600.dp)
          .fillMaxWidth()
          .padding(horizontal = MioSpacing.md, vertical = MioSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MioSpacing.xs),
      ) {
        IconButton(
          onClick = onBack,
          modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(
              Brush.verticalGradient(
                colors = listOf(MioColors.GlassSurfaceElevated, MioColors.GlassBarDeep)
              )
            )
            .border(
              width = 1.dp,
              brush = Brush.linearGradient(
                colors = listOf(MioColors.GlassRimBright, MioColors.GlassRimMid, MioColors.GlassRimSubtle)
              ),
              shape = CircleShape,
            )
            .testTag("other_profile_back_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
            contentDescription = "Back",
            tint = MioColors.PrimaryText,
          )
        }
        Text(
          text = MioCopy.OTHER_PROFILE_TITLE,
          style = MaterialTheme.typography.headlineMedium,
          color = MioColors.PrimaryText,
          fontWeight = FontWeight.Bold,
        )
      }
    }

    if (uiState.actionError != null) {
      Surface(
        shape = RoundedCornerShape(MioRadii.md),
        color = MioColors.DangerEmber.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, MioColors.DangerEmber.copy(alpha = 0.5f)),
        modifier = Modifier
          .widthIn(max = 600.dp)
          .fillMaxWidth()
          .padding(horizontal = MioSpacing.md, vertical = 4.dp)
          .clickable { onDismissActionError() },
      ) {
        Text(
          text = uiState.actionError,
          style = MaterialTheme.typography.bodyMedium,
          color = MioColors.DangerEmber,
          modifier = Modifier.padding(MioSpacing.sm),
        )
      }
    }

    when (val profileState = uiState.profileState) {
      is UiState.Loading -> {
        Box(
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth(),
        ) {
          MioLoadingState("Loading profile...")
        }
      }
      is UiState.Error -> {
        Box(
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth(),
        ) {
          MioErrorState(
            message = profileState.message,
            onRetry = onRetryProfile,
          )
        }
      }
      is UiState.Success -> {
        val profile = profileState.data
        val momentsList = (uiState.momentsState as? UiState.Success)?.data.orEmpty()
        val momentsCountLabel = when (val m = uiState.momentsState) {
          is UiState.Success -> m.data.size.toString()
          is UiState.Loading -> "…"
          is UiState.Error -> "0"
        }

        Column(
          modifier = Modifier
            .weight(1f)
            .widthIn(max = 600.dp)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(
              start = MioSpacing.md,
              end = MioSpacing.md,
              top = MioSpacing.md,
              bottom = contentPadding.calculateBottomPadding() + MioSpacing.lg,
            ),
          verticalArrangement = Arrangement.spacedBy(MioSpacing.md),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = MioSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MioSpacing.md),
          ) {
            // 1. Layered Profile Card matching own Profile screen
            Surface(
              shape = RoundedCornerShape(MioRadii.profileCard),
              color = MioColors.CardSurface,
              border = BorderStroke(
                1.dp,
                Brush.linearGradient(
                  colors = listOf(MioColors.GlassRimBright, MioColors.GlassRimMid, MioColors.GlassRimSubtle)
                ),
              ),
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 390.dp),
            ) {
              Box(modifier = Modifier.fillMaxWidth()) {
                // Card cover/banner photo filling top/upper-middle portion and fading smoothly into dark card surface
                ProfileCardBannerBackground(
                  localBannerPath = null,
                  remoteBannerUrl = profile.bannerUrl,
                  contentDescription = null,
                  bannerHeight = 250.dp,
                  modifier = Modifier.align(Alignment.TopCenter),
                )

                // Foreground layout: circular avatar on left in upper-middle area + profile identity & actions below
                Column(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                      start = MioSpacing.lg,
                      end = MioSpacing.lg,
                      top = 120.dp,
                      bottom = MioSpacing.lg,
                    ),
                  verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  ProfileCardCircularAvatar(
                    localAvatarPath = null,
                    remoteAvatarUrl = profile.avatarUrl,
                    contentDescription = profile.displayName.ifBlank { profile.username.ifBlank { MioCopy.APP_NAME } },
                    size = 96.dp,
                    modifier = Modifier.testTag("other_profile_circular_avatar"),
                  )

                  Spacer(Modifier.height(8.dp))
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                  ) {
                    Text(
                      text = profile.displayName.ifBlank { profile.username.ifBlank { MioCopy.APP_NAME } },
                      style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Bold,
                        color = MioColors.PrimaryText,
                      ),
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.weight(1f, fill = false),
                    )
                    if (profile.username.isNotBlank()) {
                      Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = "Verified",
                        tint = MioColors.RoseAccent,
                        modifier = Modifier.size(20.dp),
                      )
                    }
                  }

                  val handleLine = if (profile.username.isNotBlank()) {
                    "@${profile.username} • End-to-End Encrypted"
                  } else {
                    "End-to-End Encrypted"
                  }
                  Text(
                    text = handleLine,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MioColors.MutedText,
                  )

                  if (profile.bio.isNotBlank()) {
                    Text(
                      text = profile.bio,
                      style = MaterialTheme.typography.bodySmall,
                      color = MioColors.PrimaryText.copy(alpha = 0.9f),
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }

                  Spacer(Modifier.height(4.dp))

                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                  ) {
                    val hasCategory = profile.category.isNotBlank()
                    Box(
                      modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp)
                        .padding(end = MioSpacing.sm),
                      contentAlignment = Alignment.CenterStart,
                    ) {
                      Text(
                        text = if (hasCategory) profile.category else MioCopy.PROFILE_CATEGORY_PLACEHOLDER_OTHER,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (hasCategory) MioColors.PrimaryText else MioColors.MutedText,
                        fontWeight = if (hasCategory) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("other_profile_category_label"),
                      )
                    }

                    if (!isSelfProfile) {
                      FriendActionButton(
                        status = uiState.connectionStatus,
                        blockedByMe = uiState.blockedByMe,
                        inFlight = uiState.isFriendActionInFlight,
                        onClick = {
                          when (uiState.connectionStatus) {
                            FriendConnectionStatus.NONE -> onAddFriend()
                            FriendConnectionStatus.REQUEST_SENT -> showCancelRequestConfirm = true
                            FriendConnectionStatus.REQUEST_RECEIVED -> onAcceptRequest()
                            FriendConnectionStatus.FRIENDS -> showFriendOptionsDialog = true
                            FriendConnectionStatus.BLOCKED -> {
                              if (uiState.blockedByMe) showUnblockConfirm = true
                            }
                          }
                        },
                      )
                    }
                  }
                }
              }
            }

            // 2. Stats Row Under the Hero Card (Liquid Glass capsule bar)
            Surface(
              shape = RoundedCornerShape(24.dp),
              color = MioColors.GlassSurfaceFill,
              border = BorderStroke(
                1.dp,
                Brush.linearGradient(
                  colors = listOf(MioColors.GlassRimBright, MioColors.GlassRimMid, MioColors.GlassRimSubtle)
                ),
              ),
              modifier = Modifier
                .fillMaxWidth()
                .height(76.dp)
                .drawBehind {
                  drawRoundRect(
                    brush = Brush.verticalGradient(
                      colors = listOf(Color.White.copy(alpha = 0.08f), Color.Transparent),
                      startY = 0f,
                      endY = size.height * 0.35f,
                    ),
                    cornerRadius = CornerRadius(24.dp.toPx(), 24.dp.toPx()),
                  )
                },
            ) {
              Row(
                modifier = Modifier
                  .fillMaxSize()
                  .padding(horizontal = MioSpacing.md),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceAround,
              ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                  Text(
                    text = profile.connectionsCount.toString(),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MioColors.PrimaryText,
                    modifier = Modifier.testTag("other_profile_connections_count"),
                  )
                  Text(
                    text = "Connections",
                    style = MaterialTheme.typography.labelSmall,
                    color = MioColors.MutedText,
                  )
                }

                Box(
                  modifier = Modifier
                    .width(1.dp)
                    .height(28.dp)
                    .background(MioColors.SubtleBorder)
                )

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                  Text(
                    text = momentsCountLabel,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MioColors.PrimaryText,
                    modifier = Modifier.testTag("other_profile_moments_count"),
                  )
                  Text(
                    text = "Moments",
                    style = MaterialTheme.typography.labelSmall,
                    color = MioColors.MutedText,
                  )
                }

                Box(
                  modifier = Modifier
                    .width(1.dp)
                    .height(28.dp)
                    .background(MioColors.SubtleBorder)
                )

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                  ) {
                    Text(
                      text = if (uiState.isOnline) MioCopy.PROFILE_STATUS_ACTIVE else MioCopy.PROFILE_STATUS_PAUSED,
                      style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                      color = if (uiState.isOnline) MioColors.OnlineGreen else MioColors.MutedText,
                      modifier = Modifier.testTag("other_profile_status_text"),
                    )
                    Box(
                      modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (uiState.isOnline) MioColors.OnlineGreen else MioColors.MutedText)
                    )
                  }
                  val lastActiveLabel = if (!uiState.isOnline && uiState.lastActiveMs > 0L) {
                    com.example.ui.chats.formatLastActive(uiState.lastActiveMs, nowMs)
                  } else {
                    ""
                  }
                  Text(
                    text = lastActiveLabel.ifBlank { "Status" },
                    style = MaterialTheme.typography.labelSmall,
                    color = MioColors.MutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (lastActiveLabel.isNotBlank()) {
                      Modifier.testTag("other_profile_last_active_text")
                    } else {
                      Modifier
                    },
                  )
                }
              }
            }

            // 3. Moments Section (Read-only, fetched dynamically from Cloudinary + Cloud Firestore)
            Column(
              modifier = Modifier.fillMaxWidth(),
              verticalArrangement = Arrangement.spacedBy(MioSpacing.sm),
            ) {
              Column(
                modifier = Modifier.padding(horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
              ) {
                Text(
                  text = "Moments",
                  style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                  color = MioColors.PrimaryText,
                )
                Text(
                  text = MioCopy.OTHER_PROFILE_MOMENTS_SUBTITLE,
                  style = MaterialTheme.typography.labelSmall,
                  color = MioColors.MutedText,
                )
              }

              when (val mState = uiState.momentsState) {
                is UiState.Loading -> {
                  Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MioColors.GlassSurfaceFill,
                    border = BorderStroke(
                      1.dp,
                      Brush.linearGradient(
                        colors = listOf(MioColors.GlassRimBright, MioColors.GlassRimMid, MioColors.GlassRimSubtle)
                      ),
                    ),
                    modifier = Modifier
                      .fillMaxWidth()
                      .height(140.dp),
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      CircularProgressIndicator(
                        color = MioColors.RoseAccent,
                        modifier = Modifier.size(28.dp),
                      )
                    }
                  }
                }
                is UiState.Error -> {
                  Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MioColors.GlassSurfaceFill,
                    border = BorderStroke(1.dp, MioColors.DangerEmber.copy(alpha = 0.4f)),
                    modifier = Modifier
                      .fillMaxWidth()
                      .padding(vertical = 4.dp),
                  ) {
                    Column(
                      modifier = Modifier
                        .fillMaxWidth()
                        .padding(MioSpacing.md),
                      horizontalAlignment = Alignment.CenterHorizontally,
                      verticalArrangement = Arrangement.spacedBy(MioSpacing.xs),
                    ) {
                      Text(
                        text = mState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MioColors.MutedText,
                        textAlign = TextAlign.Center,
                      )
                      TextButton(
                        onClick = onRetryMoments,
                        modifier = Modifier.testTag("other_profile_moments_retry"),
                      ) {
                        Text("Retry", color = MioColors.RoseAccent, fontWeight = FontWeight.Bold)
                      }
                    }
                  }
                }
                is UiState.Success -> {
                  if (uiState.isMomentsLocked) {
                    Surface(
                      shape = RoundedCornerShape(24.dp),
                      color = MioColors.GlassSurfaceFill,
                      border = BorderStroke(
                        1.dp,
                        Brush.linearGradient(
                          colors = listOf(MioColors.GlassRimBright, MioColors.GlassRimMid, MioColors.GlassRimSubtle)
                        ),
                      ),
                      modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .testTag("other_profile_private_locked"),
                    ) {
                      Column(
                        modifier = Modifier
                          .fillMaxSize()
                          .padding(MioSpacing.md),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                      ) {
                        Icon(
                          imageVector = androidx.compose.material.icons.Icons.Outlined.Lock,
                          contentDescription = null,
                          tint = MioColors.RoseAccent,
                          modifier = Modifier.size(24.dp),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                          text = uiState.momentsLockedReason ?: "This account is private — send or wait for an accepted friend request to see their moments",
                          style = MaterialTheme.typography.bodySmall,
                          color = MioColors.PrimaryText,
                          textAlign = TextAlign.Center,
                        )
                      }
                    }
                  } else if (momentsList.isEmpty()) {

                    Surface(
                      shape = RoundedCornerShape(24.dp),
                      color = MioColors.GlassSurfaceFill,
                      border = BorderStroke(
                        1.dp,
                        Brush.linearGradient(
                          colors = listOf(MioColors.GlassRimBright, MioColors.GlassRimMid, MioColors.GlassRimSubtle)
                        ),
                      ),
                      modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .testTag("other_profile_empty_moments"),
                    ) {
                      Column(
                        modifier = Modifier
                          .fillMaxSize()
                          .padding(MioSpacing.md),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                      ) {
                        Text(
                          text = MioCopy.PROFILE_EMPTY_MOMENTS_TITLE,
                          style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                          color = MioColors.PrimaryText,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                          text = MioCopy.OTHER_PROFILE_EMPTY_MOMENTS_BODY,
                          style = MaterialTheme.typography.bodySmall,
                          color = MioColors.MutedText,
                          textAlign = TextAlign.Center,
                        )
                      }
                    }
                  } else {
                    val displayUsername = remember(profile.username, profile.displayName) {
                      profile.username.ifBlank { profile.displayName.ifBlank { MioCopy.APP_NAME } }
                    }
                    val cards = remember(momentsList, profile.avatarUrl, displayUsername) {
                      momentsList.mapIndexed { index, moment ->
                        val dateLabel = SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(moment.createdAtMs))
                        ImageCardData(
                          id = index,
                          avatarRes = 0,
                          imageUrl = moment.imageUrl,
                          avatarUrl = profile.avatarUrl.ifBlank { moment.resolvedAuthorAvatarUrl() },
                          username = displayUsername,
                          caption = moment.caption.ifBlank { dateLabel },
                          contentDescription = moment.caption.ifBlank { "Moment from $dateLabel" },
                        )
                      }
                    }
                    val momentOverlay = LocalMomentOverlayController.current
                    WigglingCards(
                      cards = cards,
                      initialIndex = 0,
                      hiddenCardId = momentOverlay?.hiddenCardId,
                      onCardClick = { card, bounds ->
                        if (momentOverlay != null) {
                          momentOverlay.openExpanded(card, bounds)
                        } else {
                          momentsList.getOrNull(card.id)?.let { selectedMoment = it }
                        }
                      },
                      onPinchStart = { card, bounds ->
                        momentOverlay?.startPeek(card, bounds)
                      },
                      onPinchTransform = { zoomChange, panChange ->
                        momentOverlay?.updatePeekTransform(zoomChange, panChange)
                      },
                      onPinchEnd = {
                        momentOverlay?.endPeek()
                      },
                      onMoreClick = { card ->
                        momentsList.getOrNull(card.id)?.let { selectedMoment = it }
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
  }

  selectedMoment?.let { moment ->
    MomentViewerDialog(
      moment = moment,
      isReadOnly = true,
      onDismiss = { selectedMoment = null },
    )
  }

  if (showCancelRequestConfirm) {
    AlertDialog(
      onDismissRequest = { showCancelRequestConfirm = false },
      containerColor = MioColors.CardSurface,
      title = {
        Text(MioCopy.OTHER_PROFILE_CANCEL_REQUEST_TITLE, color = MioColors.PrimaryText)
      },
      text = {
        Text(MioCopy.OTHER_PROFILE_CANCEL_REQUEST_BODY, color = MioColors.MutedText)
      },
      confirmButton = {
        TextButton(
          onClick = {
            showCancelRequestConfirm = false
            onCancelRequest()
          },
          modifier = Modifier.testTag("confirm_cancel_friend_request"),
        ) {
          Text("Cancel Request", color = MioColors.DangerEmber, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(onClick = { showCancelRequestConfirm = false }) {
          Text("Keep", color = MioColors.MutedText)
        }
      },
    )
  }

  if (showFriendOptionsDialog) {
    AlertDialog(
      onDismissRequest = { showFriendOptionsDialog = false },
      containerColor = MioColors.CardSurface,
      title = {
        Text("Connected", color = MioColors.PrimaryText)
      },
      text = {
        Text(
          text = "You are friends with this user.",
          color = MioColors.MutedText,
        )
      },
      confirmButton = {
        Button(
          onClick = {
            showFriendOptionsDialog = false
            if (uiState.chatId.isNotBlank()) {
              onOpenChat(uiState.chatId)
            }
          },
          colors = ButtonDefaults.buttonColors(containerColor = MioColors.RoseAccent),
          modifier = Modifier.testTag("other_profile_open_chat_button"),
        ) {
          Text(MioCopy.OTHER_PROFILE_OPEN_CHAT, color = MioColors.PureBlack, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(
          onClick = {
            showFriendOptionsDialog = false
            showRemoveFriendConfirm = true
          },
          modifier = Modifier.testTag("other_profile_remove_friend_option"),
        ) {
          Text(MioCopy.OTHER_PROFILE_REMOVE_FRIEND, color = MioColors.DangerEmber)
        }
      },
    )
  }

  if (showRemoveFriendConfirm) {
    AlertDialog(
      onDismissRequest = { showRemoveFriendConfirm = false },
      containerColor = MioColors.CardSurface,
      title = {
        Text(MioCopy.OTHER_PROFILE_REMOVE_TITLE, color = MioColors.DangerEmber)
      },
      text = {
        Text(MioCopy.OTHER_PROFILE_REMOVE_BODY, color = MioColors.MutedText)
      },
      confirmButton = {
        Button(
          onClick = {
            showRemoveFriendConfirm = false
            onRemoveFriend()
          },
          colors = ButtonDefaults.buttonColors(containerColor = MioColors.DangerEmber),
          modifier = Modifier.testTag("confirm_remove_friend_button"),
        ) {
          Text("Remove", color = MioColors.PureBlack, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(onClick = { showRemoveFriendConfirm = false }) {
          Text("Cancel", color = MioColors.MutedText)
        }
      },
    )
  }

  if (showUnblockConfirm) {
    AlertDialog(
      onDismissRequest = { showUnblockConfirm = false },
      containerColor = MioColors.CardSurface,
      title = {
        Text("Unblock user?", color = MioColors.PrimaryText)
      },
      text = {
        Text("Allow messages and friend requests with this user again?", color = MioColors.MutedText)
      },
      confirmButton = {
        Button(
          onClick = {
            showUnblockConfirm = false
            onUnblockUser()
          },
          colors = ButtonDefaults.buttonColors(containerColor = MioColors.RoseAccent),
        ) {
          Text("Unblock", color = MioColors.PureBlack, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(onClick = { showUnblockConfirm = false }) {
          Text("Cancel", color = MioColors.MutedText)
        }
      },
    )
  }
}

@Composable
private fun FriendActionButton(
  status: FriendConnectionStatus,
  blockedByMe: Boolean,
  inFlight: Boolean,
  onClick: () -> Unit,
) {
  val containerColor = when (status) {
    FriendConnectionStatus.NONE -> MioColors.PrimaryText
    FriendConnectionStatus.REQUEST_SENT -> MioColors.GlassSurfaceElevated
    FriendConnectionStatus.REQUEST_RECEIVED -> MioColors.RoseAccent
    FriendConnectionStatus.FRIENDS -> MioColors.PrimaryText
    FriendConnectionStatus.BLOCKED -> MioColors.CardSurface
  }
  val contentColor = when (status) {
    FriendConnectionStatus.NONE,
    FriendConnectionStatus.REQUEST_RECEIVED,
    FriendConnectionStatus.FRIENDS -> MioColors.PureBlack
    FriendConnectionStatus.REQUEST_SENT -> MioColors.PrimaryText
    FriendConnectionStatus.BLOCKED -> MioColors.MutedText
  }
  val label = when (status) {
    FriendConnectionStatus.NONE -> MioCopy.OTHER_PROFILE_ADD_FRIEND
    FriendConnectionStatus.REQUEST_SENT -> MioCopy.OTHER_PROFILE_REQUEST_SENT
    FriendConnectionStatus.REQUEST_RECEIVED -> MioCopy.OTHER_PROFILE_ACCEPT_REQUEST
    FriendConnectionStatus.FRIENDS -> MioCopy.OTHER_PROFILE_FRIENDS
    FriendConnectionStatus.BLOCKED -> MioCopy.OTHER_PROFILE_BLOCKED
  }
  val icon = when (status) {
    FriendConnectionStatus.NONE -> Icons.Outlined.PersonAdd
    FriendConnectionStatus.REQUEST_SENT -> Icons.Outlined.Schedule
    FriendConnectionStatus.REQUEST_RECEIVED,
    FriendConnectionStatus.FRIENDS -> Icons.Outlined.Check
    FriendConnectionStatus.BLOCKED -> Icons.Outlined.Block
  }
  val border = if (status == FriendConnectionStatus.REQUEST_SENT || status == FriendConnectionStatus.BLOCKED) {
    BorderStroke(1.dp, MioColors.GlassRimMid)
  } else null

  Button(
    onClick = onClick,
    enabled = !inFlight && (status != FriendConnectionStatus.BLOCKED || blockedByMe),
    colors = ButtonDefaults.buttonColors(
      containerColor = containerColor,
      contentColor = contentColor,
      disabledContainerColor = containerColor.copy(alpha = 0.6f),
      disabledContentColor = contentColor.copy(alpha = 0.7f),
    ),
    border = border,
    shape = RoundedCornerShape(MioRadii.pill),
    modifier = Modifier
      .heightIn(min = 40.dp)
      .testTag("other_profile_friend_button"),
  ) {
    if (inFlight) {
      CircularProgressIndicator(
        color = contentColor,
        strokeWidth = 2.dp,
        modifier = Modifier.size(16.dp),
      )
    } else {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = contentColor,
          modifier = Modifier.size(16.dp),
        )
        Text(
          text = label,
          color = contentColor,
          fontWeight = FontWeight.Bold,
          style = MaterialTheme.typography.labelLarge,
        )
      }
    }
  }
}
