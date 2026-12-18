package com.example.ui.notifications

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.config.MioCopy
import com.example.data.model.AppNotificationItem
import com.example.data.model.AppNotificationType
import com.example.data.model.LoginAlertDecision
import com.example.data.model.UiState
import com.example.ui.components.MioEmptyState
import com.example.ui.components.MioErrorState
import com.example.ui.components.MioLoadingState
import com.example.ui.components.rememberCachedAvatarRequest
import com.example.ui.components.rememberCachedThumbnailRequest
import com.example.ui.theme.MioColors
import com.example.ui.theme.MioRadii
import com.example.ui.theme.MioSpacing
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun NotificationsScreen(
  notificationsState: UiState<List<AppNotificationItem>>,
  currentDeviceId: String,
  nowMs: Long,
  busyNotificationIds: Set<String>,
  actionMessage: String?,
  actionError: String?,
  onBack: () -> Unit,
  onMarkSocialRead: () -> Unit,
  onLoginAlertOkay: (AppNotificationItem, () -> Unit) -> Unit,
  onLoginAlertLogoutDevice: (AppNotificationItem, () -> Unit) -> Unit,
  onOpenStoryLike: (AppNotificationItem) -> Unit,
  onOpenStoryComment: (AppNotificationItem) -> Unit,
  onRetry: () -> Unit,
  onDismissFeedback: () -> Unit,
) {
  var reopenAlertItem by remember { mutableStateOf<AppNotificationItem?>(null) }

  // Mark story like/comment notifications as read once loaded on screen entry
  LaunchedEffect(notificationsState) {
    if (notificationsState is UiState.Success) {
      val hasUnreadSocial = notificationsState.data.any {
        (it.type == AppNotificationType.STORY_LIKE || it.type == AppNotificationType.STORY_COMMENT) && !it.read
      }
      if (hasUnreadSocial) {
        onMarkSocialRead()
      }
    }
  }

  // Auto-dismiss transient feedback toast banner
  LaunchedEffect(actionMessage) {
    if (actionMessage != null) {
      delay(3500L)
      onDismissFeedback()
    }
  }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(MioColors.PureBlack)
      .testTag("notifications_screen"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .statusBarsPadding()
        .navigationBarsPadding(),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Column(
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 680.dp),
      ) {
        // Header bar
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = MioSpacing.xs, vertical = MioSpacing.xxs),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("notifications_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
              contentDescription = MioCopy.NOTIFICATIONS_BACK_DESC,
              tint = MioColors.PrimaryText,
              modifier = Modifier.size(24.dp),
            )
          }
          Spacer(modifier = Modifier.width(MioSpacing.xxs))
          Text(
            text = MioCopy.NOTIFICATIONS_TITLE,
            style = MaterialTheme.typography.titleLarge.copy(
              fontWeight = FontWeight.Bold,
              fontSize = 22.sp,
            ),
            color = MioColors.PrimaryText,
            modifier = Modifier.weight(1f),
          )
        }

        val bannerText = actionError ?: actionMessage
        if (bannerText != null) {
          val isErr = actionError != null
          Surface(
            shape = RoundedCornerShape(MioRadii.md),
            color = if (isErr) MioColors.DangerEmber.copy(alpha = 0.14f) else MioColors.CardSurface,
            border = BorderStroke(
              width = 1.dp,
              color = if (isErr) MioColors.DangerEmber.copy(alpha = 0.55f) else MioColors.SubtleBorder,
            ),
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = MioSpacing.md, vertical = MioSpacing.xxs)
              .clickable { onDismissFeedback() },
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier.padding(start = MioSpacing.sm, end = MioSpacing.xxs, top = MioSpacing.xs, bottom = MioSpacing.xs),
            ) {
              Text(
                text = bannerText,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isErr) MioColors.DangerEmber else MioColors.PrimaryText,
                modifier = Modifier.weight(1f),
              )
              IconButton(
                onClick = onDismissFeedback,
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

        when (notificationsState) {
          is UiState.Loading -> MioLoadingState(MioCopy.NOTIFICATIONS_LOADING)
          is UiState.Error -> MioErrorState(
            message = notificationsState.message,
            onRetry = onRetry,
          )
          is UiState.Success -> {
            val allItems = notificationsState.data
            if (allItems.isEmpty()) {
              Box(
                modifier = Modifier
                  .fillMaxSize()
                  .padding(horizontal = MioSpacing.lg),
                contentAlignment = Alignment.Center,
              ) {
                MioEmptyState(
                  title = MioCopy.NOTIFICATIONS_EMPTY_TITLE,
                  body = MioCopy.NOTIFICATIONS_EMPTY_BODY,
                  iconRes = R.drawable.ic_notifications_bell,
                )
              }
            } else {
              val securityAlerts = remember(allItems) {
                allItems.filter { it.type == AppNotificationType.NEW_DEVICE_LOGIN }
              }
              val activityItems = remember(allItems) {
                allItems.filter {
                  it.type == AppNotificationType.STORY_LIKE || it.type == AppNotificationType.STORY_COMMENT
                }
              }

              LazyColumn(
                modifier = Modifier
                  .fillMaxSize()
                  .testTag("notifications_list"),
                contentPadding = PaddingValues(bottom = MioSpacing.xl),
              ) {
                if (securityAlerts.isNotEmpty()) {
                  item(key = "section_security") {
                    Text(
                      text = MioCopy.NOTIFICATIONS_SECTION_SECURITY,
                      style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                      color = MioColors.PrimaryText,
                      modifier = Modifier.padding(
                        start = MioSpacing.md,
                        end = MioSpacing.md,
                        top = MioSpacing.sm,
                        bottom = MioSpacing.xs,
                      ),
                    )
                  }
                  items(securityAlerts, key = { it.id }) { alert ->
                    LoginAlertCard(
                      item = alert,
                      currentDeviceId = currentDeviceId,
                      nowMs = nowMs,
                      isBusy = alert.id in busyNotificationIds,
                      onOkay = { onLoginAlertOkay(alert) {} },
                      onLogoutDevice = { onLoginAlertLogoutDevice(alert) {} },
                      onTapCard = {
                        if (alert.isActionableLoginAlert(currentDeviceId)) {
                          when {
                            alert.loginDecision == LoginAlertDecision.PENDING -> reopenAlertItem = alert
                            alert.canReopenLoginDecision(nowMs) -> reopenAlertItem = alert
                          }
                        }
                      },
                    )
                  }
                }

                if (activityItems.isNotEmpty()) {
                  item(key = "section_activity") {
                    Text(
                      text = MioCopy.NOTIFICATIONS_SECTION_ACTIVITY,
                      style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                      color = MioColors.PrimaryText,
                      modifier = Modifier.padding(
                        start = MioSpacing.md,
                        end = MioSpacing.md,
                        top = MioSpacing.md,
                        bottom = MioSpacing.xs,
                      ),
                    )
                  }
                  items(activityItems, key = { it.id }) { item ->
                    SocialNotificationRow(
                      item = item,
                      nowMs = nowMs,
                      onClick = {
                        when (item.type) {
                          AppNotificationType.STORY_LIKE -> onOpenStoryLike(item)
                          AppNotificationType.STORY_COMMENT -> onOpenStoryComment(item)
                          AppNotificationType.NEW_DEVICE_LOGIN -> Unit
                        }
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

  val dialogItem = reopenAlertItem
  if (dialogItem != null) {
    val stillReopenable = dialogItem.loginDecision == LoginAlertDecision.PENDING ||
      dialogItem.canReopenLoginDecision(nowMs)
    val isBusy = dialogItem.id in busyNotificationIds

    AlertDialog(
      onDismissRequest = { if (!isBusy) reopenAlertItem = null },
      containerColor = MioColors.CardSurface,
      title = {
        Text(
          text = MioCopy.NOTIFICATIONS_LOGIN_DIALOG_TITLE,
          style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
          color = MioColors.PrimaryText,
        )
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(MioSpacing.xs)) {
          Text(
            text = MioCopy.NOTIFICATIONS_LOGIN_DIALOG_BODY,
            style = MaterialTheme.typography.bodyMedium,
            color = MioColors.MutedText,
          )
          Spacer(modifier = Modifier.height(MioSpacing.xxs))
          Surface(
            shape = RoundedCornerShape(MioRadii.md),
            color = MioColors.PureBlack,
            border = BorderStroke(1.dp, MioColors.SubtleBorder),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(MioSpacing.sm),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              val deviceLine = listOf(dialogItem.deviceModel, dialogItem.osVersion)
                .filter { it.isNotBlank() }
                .joinToString(" · ")
              Text(
                text = deviceLine.ifBlank { "New device" },
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MioColors.PrimaryText,
              )
              Text(
                text = formatLoginDateTime(dialogItem.createdAtMs),
                style = MaterialTheme.typography.labelMedium,
                color = MioColors.MutedText,
              )
              Text(
                text = dialogItem.locationLabel.ifBlank { MioCopy.NOTIFICATIONS_LOCATION_UNKNOWN },
                style = MaterialTheme.typography.labelMedium,
                color = MioColors.MutedText,
              )
            }
          }
          if (dialogItem.loginDecision == LoginAlertDecision.OKAY && stillReopenable) {
            val minsLeft = formatRemainingMinutes(dialogItem.remainingReopenMs(nowMs))
            Text(
              text = "$minsLeft left to change your response",
              style = MaterialTheme.typography.labelSmall,
              color = MioColors.RoseAccent,
            )
          }
        }
      },
      confirmButton = {
        if (stillReopenable) {
          Button(
            onClick = {
              onLoginAlertLogoutDevice(dialogItem) {
                reopenAlertItem = null
              }
            },
            enabled = !isBusy,
            colors = ButtonDefaults.buttonColors(
              containerColor = MioColors.DangerEmber,
              contentColor = MioColors.PureBlack,
            ),
            modifier = Modifier
              .heightIn(min = MioSpacing.minTouchTarget)
              .testTag("dialog_logout_device_button"),
          ) {
            if (isBusy) {
              CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                color = MioColors.PureBlack,
                strokeWidth = 2.dp,
              )
            } else {
              Text(MioCopy.NOTIFICATIONS_LOGIN_LOGOUT_CTA, fontWeight = FontWeight.Bold)
            }
          }
        }
      },
      dismissButton = {
        OutlinedButton(
          onClick = {
            if (dialogItem.loginDecision == LoginAlertDecision.PENDING) {
              onLoginAlertOkay(dialogItem) {
                reopenAlertItem = null
              }
            } else {
              reopenAlertItem = null
            }
          },
          enabled = !isBusy,
          border = BorderStroke(1.dp, MioColors.SubtleBorder),
          modifier = Modifier
            .heightIn(min = MioSpacing.minTouchTarget)
            .testTag("dialog_okay_device_button"),
        ) {
          Text(MioCopy.NOTIFICATIONS_LOGIN_OKAY_CTA, color = MioColors.PrimaryText)
        }
      },
    )
  }
}

@Composable
private fun LoginAlertCard(
  item: AppNotificationItem,
  currentDeviceId: String,
  nowMs: Long,
  isBusy: Boolean,
  onOkay: () -> Unit,
  onLogoutDevice: () -> Unit,
  onTapCard: () -> Unit,
) {
  val isThisDevice = item.targetDeviceId.isBlank() || item.targetDeviceId == currentDeviceId
  val isPending = !isThisDevice && item.loginDecision == LoginAlertDecision.PENDING
  val isOkay = !isThisDevice && item.loginDecision == LoginAlertDecision.OKAY
  val isLoggedOut = !isThisDevice && item.loginDecision == LoginAlertDecision.LOGGED_OUT
  val canReopen = isOkay && item.canReopenLoginDecision(nowMs)
  val cardBorderColor = if (isPending) {
    MioColors.NotificationRed.copy(alpha = 0.50f)
  } else {
    MioColors.SubtleBorder
  }

  Surface(
    shape = RoundedCornerShape(MioRadii.lg),
    color = MioColors.CardSurface,
    border = BorderStroke(1.dp, cardBorderColor),
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = MioSpacing.md, vertical = 6.dp)
      .clip(RoundedCornerShape(MioRadii.lg))
      .clickable(
        enabled = !isThisDevice && (isPending || canReopen),
        onClick = onTapCard,
      )
      .testTag("login_alert_card_${item.id}"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(MioSpacing.md),
      verticalArrangement = Arrangement.spacedBy(MioSpacing.xs),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MioSpacing.sm),
      ) {
        Box(
          modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(
              if (isPending) {
                MioColors.NotificationRed.copy(alpha = 0.16f)
              } else {
                MioColors.PureBlack
              },
            ),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Outlined.Devices,
            contentDescription = null,
            tint = if (isPending) MioColors.NotificationRed else MioColors.MutedText,
            modifier = Modifier.size(22.dp),
          )
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = if (isThisDevice) {
              MioCopy.NOTIFICATIONS_LOGIN_THIS_DEVICE_TITLE
            } else {
              MioCopy.NOTIFICATIONS_LOGIN_TITLE
            },
            style = MaterialTheme.typography.titleSmall.copy(
              fontWeight = FontWeight.Bold,
              fontSize = 15.sp,
            ),
            color = MioColors.PrimaryText,
          )
          val deviceSummary = listOf(item.deviceModel, item.osVersion)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
          if (deviceSummary.isNotBlank()) {
            Text(
              text = deviceSummary,
              style = MaterialTheme.typography.bodySmall,
              color = MioColors.MutedText,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        if (isPending) {
          Box(
            modifier = Modifier
              .size(10.dp)
              .clip(CircleShape)
              .background(MioColors.NotificationRed),
          )
        }
      }

      // Date/Time & Location rows (Instagram-style login alert details)
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(MioRadii.sm))
          .background(MioColors.PureBlack)
          .padding(horizontal = MioSpacing.sm, vertical = MioSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(
            imageVector = Icons.Outlined.Schedule,
            contentDescription = null,
            tint = MioColors.MutedText,
            modifier = Modifier.size(15.dp),
          )
          Text(
            text = formatLoginDateTime(item.createdAtMs),
            style = MaterialTheme.typography.labelMedium,
            color = MioColors.PrimaryText,
          )
        }
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(
            imageVector = Icons.Outlined.LocationOn,
            contentDescription = null,
            tint = MioColors.MutedText,
            modifier = Modifier.size(15.dp),
          )
          Text(
            text = item.locationLabel.ifBlank { MioCopy.NOTIFICATIONS_LOCATION_UNKNOWN },
            style = MaterialTheme.typography.labelMedium,
            color = MioColors.PrimaryText,
          )
        }
      }

      when {
        isThisDevice -> {
          Surface(
            shape = RoundedCornerShape(MioRadii.pill),
            color = MioColors.PureBlack,
            border = BorderStroke(1.dp, MioColors.SubtleBorder),
          ) {
            Text(
              text = MioCopy.NOTIFICATIONS_LOGIN_THIS_DEVICE_LABEL,
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
              color = MioColors.MutedText,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
          }
        }
        isPending -> {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(MioSpacing.xs),
          ) {
            Button(
              onClick = onLogoutDevice,
              enabled = !isBusy,
              colors = ButtonDefaults.buttonColors(
                containerColor = MioColors.DangerEmber,
                contentColor = MioColors.PureBlack,
              ),
              shape = RoundedCornerShape(MioRadii.md),
              modifier = Modifier
                .weight(1f)
                .heightIn(min = MioSpacing.minTouchTarget)
                .testTag("login_alert_logout_${item.id}"),
            ) {
              if (isBusy) {
                CircularProgressIndicator(
                  modifier = Modifier.size(16.dp),
                  color = MioColors.PureBlack,
                  strokeWidth = 2.dp,
                )
              } else {
                Icon(
                  imageVector = Icons.Outlined.Logout,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text = MioCopy.NOTIFICATIONS_LOGIN_LOGOUT_CTA,
                  fontWeight = FontWeight.Bold,
                  fontSize = 14.sp,
                )
              }
            }
            OutlinedButton(
              onClick = onOkay,
              enabled = !isBusy,
              border = BorderStroke(1.dp, MioColors.SubtleBorder),
              shape = RoundedCornerShape(MioRadii.md),
              modifier = Modifier
                .weight(1f)
                .heightIn(min = MioSpacing.minTouchTarget)
                .testTag("login_alert_okay_${item.id}"),
            ) {
              Text(
                text = MioCopy.NOTIFICATIONS_LOGIN_OKAY_CTA,
                color = MioColors.PrimaryText,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
              )
            }
          }
          Text(
            text = MioCopy.NOTIFICATIONS_LOGIN_PENDING_HINT,
            style = MaterialTheme.typography.labelSmall,
            color = MioColors.MutedText,
          )
        }
        isOkay -> {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector = Icons.Outlined.CheckCircle,
                contentDescription = null,
                tint = MioColors.OnlineGreen,
                modifier = Modifier.size(16.dp),
              )
              Text(
                text = MioCopy.NOTIFICATIONS_LOGIN_CONFIRMED_LABEL,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MioColors.OnlineGreen,
              )
            }
            Text(
              text = if (canReopen) {
                "${MioCopy.NOTIFICATIONS_LOGIN_REOPEN_HINT} · ${formatRemainingMinutes(item.remainingReopenMs(nowMs))}"
              } else {
                MioCopy.NOTIFICATIONS_LOGIN_WINDOW_CLOSED
              },
              style = MaterialTheme.typography.labelSmall,
              color = if (canReopen) MioColors.RoseAccent else MioColors.MutedText,
            )
          }
        }
        isLoggedOut -> {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector = Icons.Outlined.Logout,
              contentDescription = null,
              tint = MioColors.DangerEmber,
              modifier = Modifier.size(16.dp),
            )
            Text(
              text = MioCopy.NOTIFICATIONS_LOGIN_LOGGED_OUT_LABEL,
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
              color = MioColors.DangerEmber,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun SocialNotificationRow(
  item: AppNotificationItem,
  nowMs: Long,
  onClick: () -> Unit,
) {
  val isLike = item.type == AppNotificationType.STORY_LIKE
  val actorLabel = item.actorDisplayName.ifBlank {
    item.actorUsername.ifBlank { "Someone" }
  }
  val timeAgo = remember(item.createdAtMs, nowMs) { formatCompactRelativeTime(item.createdAtMs, nowMs) }

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onClick)
      .testTag("notification_row_${item.id}"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 70.dp)
        .padding(horizontal = MioSpacing.md, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(MioSpacing.sm),
    ) {
      // Avatar with overlapping like/comment icon badge
      Box(modifier = Modifier.size(46.dp)) {
        Box(
          modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(MioColors.CardSurface),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            painter = painterResource(id = R.drawable.ic_chat_avatar),
            contentDescription = null,
            tint = MioColors.PrimaryText,
            modifier = Modifier.size(22.dp),
          )
          if (item.actorAvatarUrl.isNotBlank()) {
            AsyncImage(
              model = rememberCachedAvatarRequest(url = item.actorAvatarUrl, sizeDp = 44.dp),
              contentDescription = actorLabel,
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize(),
            )
          }
        }
        Box(
          modifier = Modifier
            .align(Alignment.BottomEnd)
            .size(18.dp)
            .clip(CircleShape)
            .background(MioColors.PureBlack)
            .padding(2.dp),
          contentAlignment = Alignment.Center,
        ) {
          Box(
            modifier = Modifier
              .fillMaxSize()
              .clip(CircleShape)
              .background(if (isLike) MioColors.NotificationRed else MioColors.RoseAccent),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = if (isLike) Icons.Filled.Favorite else Icons.Filled.ChatBubble,
              contentDescription = null,
              tint = MioColors.PrimaryText,
              modifier = Modifier.size(9.dp),
            )
          }
        }
      }

      // Copy body
      val bodyText = remember(actorLabel, item.type, item.commentText, timeAgo) {
        buildAnnotatedString {
          withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = MioColors.PrimaryText)) {
            append(actorLabel)
          }
          append(" ")
          if (isLike) {
            withStyle(SpanStyle(color = MioColors.PrimaryText)) {
              append(MioCopy.NOTIFICATIONS_STORY_LIKE_TEXT)
            }
          } else {
            withStyle(SpanStyle(color = MioColors.PrimaryText)) {
              append(MioCopy.NOTIFICATIONS_STORY_COMMENT_TEXT)
            }
            if (item.commentText.isNotBlank()) {
              append(" ")
              withStyle(SpanStyle(color = MioColors.MutedText)) {
                append("\"${item.commentText}\"")
              }
            }
          }
          if (timeAgo.isNotBlank()) {
            append("  ")
            withStyle(SpanStyle(color = MioColors.MutedText, fontSize = 12.sp)) {
              append(timeAgo)
            }
          }
        }
      }
      Text(
        text = bodyText,
        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 19.sp),
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )

      if (!item.read) {
        Box(
          modifier = Modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(MioColors.NotificationRed),
        )
      }

      // Story thumbnail preview
      if (item.storyImageUrl.isNotBlank()) {
        AsyncImage(
          model = rememberCachedThumbnailRequest(url = item.storyImageUrl, widthDp = 42.dp, heightDp = 54.dp),
          contentDescription = MioCopy.NOTIFICATIONS_VIEW_STORY_DESC,
          contentScale = ContentScale.Crop,
          modifier = Modifier
            .size(width = 42.dp, height = 54.dp)
            .clip(RoundedCornerShape(MioRadii.sm))
            .background(MioColors.CardSurface),
        )
      }
    }

    HorizontalDivider(
      color = MioColors.ChatListDivider,
      thickness = 0.5.dp,
      modifier = Modifier.padding(start = 74.dp),
    )
  }
}

private fun formatLoginDateTime(timestampMs: Long): String {
  if (timestampMs <= 0L) return ""
  val formatter = SimpleDateFormat("MMM d, yyyy · h:mm a", Locale.getDefault())
  return formatter.format(Date(timestampMs))
}

private fun formatRemainingMinutes(remainingMs: Long): String {
  val totalMinutes = ((remainingMs + 59_999L) / 60_000L).coerceAtLeast(1L)
  return "${totalMinutes}m left"
}

private fun formatCompactRelativeTime(timestampMs: Long, nowMs: Long): String {
  if (timestampMs <= 0L) return ""
  val diffMs = (nowMs - timestampMs).coerceAtLeast(0L)
  val mins = diffMs / 60_000L
  return when {
    mins < 1L -> "now"
    mins < 60L -> "${mins}m"
    mins < 60L * 24L -> "${mins / 60L}h"
    mins < 60L * 24L * 7L -> "${mins / (60L * 24L)}d"
    else -> "${mins / (60L * 24L * 7L)}w"
  }
}
