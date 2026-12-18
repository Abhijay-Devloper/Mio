package com.example.ui.chats

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CallMade
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.AlarmOff
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.MarkChatUnread
import androidx.compose.material.icons.outlined.PhoneDisabled
import androidx.compose.material.icons.outlined.PhoneEnabled
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.config.MioCopy
import com.example.data.model.ChatListThreadMeta
import com.example.data.model.ChatMuteDuration
import com.example.data.model.ChatReminderPreset
import com.example.data.model.ChatThreadPreview
import com.example.ui.components.drawLiquidGlassRoundedRim
import com.example.ui.components.liquidGlassBackdropBlur
import com.example.ui.components.liquidGlassLensShader
import com.example.ui.theme.MioColors
import com.example.ui.theme.MioLiquidPhysics
import com.example.ui.theme.MioMotion
import com.example.ui.theme.MioRadii
import com.example.ui.theme.MioSpacing
import kotlin.math.roundToInt

private enum class ChatOptionSubTrayMode {
  NONE,
  MUTE_MESSAGES,
  MUTE_CALLS,
  SET_REMINDER,
}

private data class ChatOptionMenuSnapshot(
  val chat: ChatThreadPreview,
  val meta: ChatListThreadMeta,
  val anchorBoundsInRoot: Rect,
)

/**
 * Floating crystal-clear liquid glass option tray shown when long-pressing a chat row.
 * Uses the same crisp Anchored Scale + Fade transition as the emoji reaction tray and
 * message context menu. Tapping Mute messages, Mute calls, or Set reminder opens a
 * second overlapping liquid glass pill tray ("Mute duration" / "Remind me"), just like
 * the stacked " More " overlay on chat bubbles.
 */
@Composable
fun ChatListOptionMenuOverlay(
  visible: Boolean,
  chat: ChatThreadPreview?,
  meta: ChatListThreadMeta,
  anchorBoundsInRoot: Rect,
  backdropLayer: GraphicsLayer?,
  backdropOriginInRoot: Offset,
  onTogglePin: (ChatThreadPreview) -> Unit,
  onToggleUnread: (ChatThreadPreview, Boolean) -> Unit,
  onMuteMessages: (ChatThreadPreview, ChatMuteDuration) -> Unit,
  onUnmuteMessages: (ChatThreadPreview) -> Unit,
  onMuteCalls: (ChatThreadPreview, ChatMuteDuration) -> Unit,
  onUnmuteCalls: (ChatThreadPreview) -> Unit,
  onSetReminder: (ChatThreadPreview, ChatReminderPreset) -> Unit,
  onClearReminder: (ChatThreadPreview) -> Unit,
  onAddShortcut: (ChatThreadPreview) -> Unit,
  onDeleteChat: (ChatThreadPreview) -> Unit,
  onDismiss: () -> Unit,
  onActiveStateChanged: (Boolean) -> Unit,
  extraBottomInsetDp: Dp = 0.dp,
) {
  val isRequestedVisible = visible && chat != null
  var snapshot by remember { mutableStateOf<ChatOptionMenuSnapshot?>(null) }
  val visibleState = remember { MutableTransitionState(false) }

  if (isRequestedVisible && chat != null) {
    val latest = ChatOptionMenuSnapshot(
      chat = chat,
      meta = meta,
      anchorBoundsInRoot = anchorBoundsInRoot,
    )
    if (snapshot != latest) {
      snapshot = latest
    }
  }

  LaunchedEffect(isRequestedVisible) {
    if (isRequestedVisible) {
      onActiveStateChanged(true)
      visibleState.targetState = true
    } else {
      visibleState.targetState = false
    }
  }

  LaunchedEffect(visibleState.currentState, visibleState.targetState, isRequestedVisible) {
    if (!isRequestedVisible && !visibleState.currentState && !visibleState.targetState) {
      snapshot = null
      onActiveStateChanged(false)
    }
  }

  DisposableEffect(Unit) {
    onDispose { onActiveStateChanged(false) }
  }

  val activeSnapshot = snapshot ?: return
  val activeChat = activeSnapshot.chat
  val activeMeta = activeSnapshot.meta
  val activeAnchorBounds = activeSnapshot.anchorBoundsInRoot
  val nowMs = remember(activeChat.chatId, isRequestedVisible) { System.currentTimeMillis() }

  val isPinned = activeMeta.isPinned
  val isUnread = activeChat.unreadCount > 0 || activeMeta.isMarkedUnread
  val areMessagesMuted = activeMeta.areMessagesMuted(nowMs)
  val areCallsMuted = activeMeta.areCallsMuted(nowMs)
  val hasReminder = activeMeta.hasActiveReminder(nowMs)

  var subTrayMode by remember(activeChat.chatId, isRequestedVisible) {
    mutableStateOf(ChatOptionSubTrayMode.NONE)
  }
  val isSubTrayExpanded = subTrayMode != ChatOptionSubTrayMode.NONE

  BackHandler(enabled = isRequestedVisible) {
    if (isSubTrayExpanded) {
      subTrayMode = ChatOptionSubTrayMode.NONE
    } else {
      onDismiss()
    }
  }

  val density = LocalDensity.current
  val haptic = LocalHapticFeedback.current

  var rootSize by remember { mutableStateOf(IntSize.Zero) }
  var rootOriginInRoot by remember { mutableStateOf(Offset.Zero) }
  var primaryTraySize by remember(activeChat.chatId) { mutableStateOf(IntSize.Zero) }
  var secondaryTraySize by remember(activeChat.chatId) { mutableStateOf(IntSize.Zero) }
  var muteMessagesBoundsInRoot by remember(activeChat.chatId) { mutableStateOf(Rect.Zero) }
  var muteCallsBoundsInRoot by remember(activeChat.chatId) { mutableStateOf(Rect.Zero) }
  var reminderBoundsInRoot by remember(activeChat.chatId) { mutableStateOf(Rect.Zero) }

  val subTrayProgress by animateFloatAsState(
    targetValue = if (isSubTrayExpanded) 1f else 0f,
    animationSpec = tween(
      durationMillis = if (isSubTrayExpanded) MioMotion.overlayEnterMs else MioMotion.overlayExitMs,
      easing = if (isSubTrayExpanded) FastOutSlowInEasing else FastOutLinearInEasing,
    ),
    label = "ChatOptionSubTrayShift",
  )

  val topSafePx = WindowInsets.statusBars.getTop(density).toFloat()
  val navBottomPx = WindowInsets.navigationBars.exclude(WindowInsets.ime).getBottom(density).toFloat()
  val extraBottomPx = with(density) { extraBottomInsetDp.toPx() }
  val bottomSafePx = maxOf(navBottomPx, extraBottomPx)
  val marginPx = with(density) { MioLiquidPhysics.contextMenuScreenMarginDp.dp.toPx() }
  val overlapPx = with(density) { MioLiquidPhysics.chatOptionDurationOverlapDp.dp.toPx() }
  val bottomOffsetPx = with(density) { MioLiquidPhysics.chatOptionDurationBottomOffsetDp.dp.toPx() }
  val estPrimaryWidthPx = with(density) { MioLiquidPhysics.chatOptionMenuWidthDp.dp.toPx() }
  val estSecondaryWidthPx = with(density) { MioLiquidPhysics.chatOptionDurationTrayWidthDp.dp.toPx() }
  val estSecondaryHeightPx = with(density) { 216.dp.toPx() }

  val actualPrimaryW = if (primaryTraySize.width > 0) primaryTraySize.width.toFloat() else estPrimaryWidthPx
  val actualPrimaryH = primaryTraySize.height.toFloat()
  val actualSecondaryW = if (secondaryTraySize.width > 0) secondaryTraySize.width.toFloat() else estSecondaryWidthPx
  val actualSecondaryH = if (secondaryTraySize.height > 0) secondaryTraySize.height.toFloat() else estSecondaryHeightPx

  val minX = marginPx
  val maxPrimaryX = (rootSize.width - actualPrimaryW - marginPx).coerceAtLeast(minX)
  val minY = topSafePx + marginPx
  val maxPrimaryY = (rootSize.height - actualPrimaryH - bottomSafePx - marginPx).coerceAtLeast(minY)

  val anchorCenterY = if (activeAnchorBounds.height > 0f) {
    activeAnchorBounds.center.y - rootOriginInRoot.y
  } else {
    rootSize.height * 0.5f
  }
  val anchorCenterX = if (activeAnchorBounds.width > 0f) {
    activeAnchorBounds.center.x - rootOriginInRoot.x
  } else {
    rootSize.width * 0.5f
  }

  // Position primary tray slightly right-of-center overlapping chat rows like the reference screenshot
  val preferredPrimaryX = if (rootSize.width > 0) {
    (rootSize.width - actualPrimaryW - with(density) { 42.dp.toPx() }).coerceIn(minX, maxPrimaryX)
  } else {
    minX
  }
  val preferredPrimaryY = if (rootSize.height > 0 && actualPrimaryH > 0f) {
    val startY = if (activeAnchorBounds.height > 0f) {
      (activeAnchorBounds.bottom - rootOriginInRoot.y) - with(density) { 10.dp.toPx() }
    } else {
      (rootSize.height - actualPrimaryH) * 0.5f
    }
    startY.coerceIn(minY, maxPrimaryY)
  } else {
    minY
  }

  // When the 2nd floating duration tray pops out on the bottom-right, gently nudge primary tray
  // left/up if needed so both overlapping glass trays sit gracefully within safe margins.
  val maxSecondaryX = (rootSize.width - actualSecondaryW - marginPx).coerceAtLeast(minX)
  val maxSecondaryY = (rootSize.height - actualSecondaryH - bottomSafePx - marginPx).coerceAtLeast(minY)
  val targetPairLeft = (rootSize.width - actualPrimaryW - actualSecondaryW + overlapPx * 2.6f - marginPx)
    .coerceIn(minX, maxPrimaryX)
  val shiftLeftPx = (preferredPrimaryX - targetPairLeft).coerceAtLeast(0f)
  val tray1X = (preferredPrimaryX - shiftLeftPx * subTrayProgress).coerceIn(minX, maxPrimaryX)

  val rawTray2Y = (preferredPrimaryY + actualPrimaryH - actualSecondaryH + bottomOffsetPx)
  val upwardLiftForPair = (rawTray2Y - maxSecondaryY).coerceAtLeast(0f)
  val tray1Y = (preferredPrimaryY - upwardLiftForPair * subTrayProgress).coerceIn(minY, maxPrimaryY)

  val tray2X = (tray1X + actualPrimaryW - overlapPx * 2.8f).coerceIn(minX, maxSecondaryX)
  val tray2Y = (tray1Y + actualPrimaryH - actualSecondaryH + bottomOffsetPx).coerceIn(minY, maxSecondaryY)

  val trayShape = RoundedCornerShape(MioRadii.contextMenu)
  val fallbackOrigin = TransformOrigin(0.55f, 0.1f)
  val primaryTransformOrigin = if (activeAnchorBounds.width > 0f && activeAnchorBounds.height > 0f) {
    computeAnchoredTransformOrigin(
      anchorCenterInOverlaySpace = Offset(anchorCenterX, anchorCenterY),
      overlayLeft = tray1X,
      overlayTop = tray1Y,
      overlayWidth = primaryTraySize.width,
      overlayHeight = primaryTraySize.height,
      fallback = fallbackOrigin,
    )
  } else {
    fallbackOrigin
  }

  val activeSubTriggerBounds = when (subTrayMode) {
    ChatOptionSubTrayMode.MUTE_MESSAGES -> muteMessagesBoundsInRoot
    ChatOptionSubTrayMode.MUTE_CALLS -> muteCallsBoundsInRoot
    ChatOptionSubTrayMode.SET_REMINDER -> reminderBoundsInRoot
    ChatOptionSubTrayMode.NONE -> Rect.Zero
  }
  val secondaryTransformOrigin = if (activeSubTriggerBounds.width > 0f && secondaryTraySize.width > 0) {
    val triggerCenter = Offset(
      x = activeSubTriggerBounds.right - rootOriginInRoot.x,
      y = activeSubTriggerBounds.center.y - rootOriginInRoot.y,
    )
    computeAnchoredTransformOrigin(
      anchorCenterInOverlaySpace = triggerCenter,
      overlayLeft = tray2X,
      overlayTop = tray2Y,
      overlayWidth = secondaryTraySize.width,
      overlayHeight = secondaryTraySize.height,
      fallback = TransformOrigin(0.1f, 0.35f),
    )
  } else {
    TransformOrigin(0.1f, 0.35f)
  }

  val scrimAlpha by animateFloatAsState(
    targetValue = if (visibleState.targetState) MioColors.ContextMenuScrim.alpha else 0f,
    animationSpec = tween(
      durationMillis = if (visibleState.targetState) MioMotion.overlayEnterMs else MioMotion.overlayExitMs,
      easing = if (visibleState.targetState) FastOutSlowInEasing else FastOutLinearInEasing,
    ),
    label = "ChatOptionScrimAlpha",
  )

  // Mirror the stacked " More " overlay feel: primary tray softens gracefully when 2nd tray is open
  val primaryDimAlpha = 1f - 0.32f * subTrayProgress
  val primaryDimScale = 1f - 0.03f * subTrayProgress

  Box(
    modifier = Modifier
      .fillMaxSize()
      .onSizeChanged { rootSize = it }
      .onGloballyPositioned { coords ->
        if (coords.isAttached) {
          rootOriginInRoot = coords.positionInRoot()
        }
      }
      .background(MioColors.ContextMenuScrim.copy(alpha = scrimAlpha))
      .pointerInput(isRequestedVisible, isSubTrayExpanded) {
        if (!isRequestedVisible) return@pointerInput
        detectTapGestures {
          if (isSubTrayExpanded) {
            subTrayMode = ChatOptionSubTrayMode.NONE
          } else {
            onDismiss()
          }
        }
      }
      .testTag("chat_option_menu_scrim"),
  ) {
    // TRAY 1: Primary Floating Liquid Glass Option Tray (matching Image 1 + emoji tray animation)
    Box(
      modifier = Modifier
        .offset { IntOffset(tray1X.roundToInt(), tray1Y.roundToInt()) },
    ) {
      AnimatedVisibility(
        visibleState = visibleState,
        enter = fadeIn(
          animationSpec = tween(
            durationMillis = MioMotion.overlayEnterMs,
            easing = FastOutSlowInEasing,
          ),
        ) + scaleIn(
          animationSpec = tween(
            durationMillis = MioMotion.overlayEnterMs,
            easing = FastOutSlowInEasing,
          ),
          initialScale = MioMotion.overlayInitialScale,
          transformOrigin = primaryTransformOrigin,
        ),
        exit = fadeOut(
          animationSpec = tween(
            durationMillis = MioMotion.overlayExitMs,
            easing = FastOutLinearInEasing,
          ),
        ) + scaleOut(
          animationSpec = tween(
            durationMillis = MioMotion.overlayExitMs,
            easing = FastOutLinearInEasing,
          ),
          targetScale = MioMotion.overlayExitScale,
          transformOrigin = primaryTransformOrigin,
        ),
      ) {
        Box(
          modifier = Modifier
            .widthIn(max = MioLiquidPhysics.chatOptionMenuWidthDp.dp)
            .fillMaxWidth()
            .onSizeChanged { primaryTraySize = it }
            .graphicsLayer {
              scaleX = primaryDimScale
              scaleY = primaryDimScale
              transformOrigin = primaryTransformOrigin
            }
            .shadow(
              elevation = 24.dp * primaryDimAlpha,
              shape = trayShape,
              ambientColor = Color.Black.copy(alpha = 0.72f),
              spotColor = Color.Black.copy(alpha = 0.56f),
            )
            .clip(trayShape)
            .pointerInput(Unit) {
              detectTapGestures {}
            }
            .drawWithContent {
              drawContent()
              drawLiquidGlassRoundedRim(
                cornerRadiusDp = MioRadii.contextMenu,
              )
            }
            .testTag("chat_option_menu_tray"),
        ) {
          ChatOptionGlassBackdrop(
            traySize = primaryTraySize,
            trayX = tray1X,
            trayY = tray1Y,
            rootOriginInRoot = rootOriginInRoot,
            backdropLayer = backdropLayer,
            backdropOriginInRoot = backdropOriginInRoot,
            glassTop = MioColors.ContextMenuGlassTop,
            glassBottom = MioColors.ContextMenuGlassBottom,
            modifier = Modifier.matchParentSize(),
          )

          if (subTrayProgress > 0.001f) {
            Box(
              modifier = Modifier
                .matchParentSize()
                .background(MioColors.PureBlack.copy(alpha = 0.28f * subTrayProgress)),
            )
          }

          Column(
            modifier = Modifier
              .fillMaxWidth()
              .graphicsLayer {
                alpha = primaryDimAlpha
              }
              .padding(vertical = MioSpacing.xs),
          ) {
            ChatOptionRow(
              icon = Icons.Outlined.PushPin,
              label = if (isPinned) MioCopy.CHAT_OPTION_UNPIN else MioCopy.CHAT_OPTION_PIN,
              modifier = Modifier.testTag("chat_option_pin"),
              onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onTogglePin(activeChat)
                onDismiss()
              },
            )

            ChatOptionRow(
              icon = if (hasReminder) Icons.Outlined.AlarmOff else Icons.Outlined.Alarm,
              label = if (hasReminder) MioCopy.CHAT_OPTION_CLEAR_REMINDER else MioCopy.CHAT_OPTION_SET_REMINDER,
              modifier = Modifier
                .onGloballyPositioned { coords ->
                  if (coords.isAttached) reminderBoundsInRoot = coords.boundsInRoot()
                }
                .testTag("chat_option_reminder"),
              onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                if (hasReminder) {
                  onClearReminder(activeChat)
                  onDismiss()
                } else {
                  subTrayMode = ChatOptionSubTrayMode.SET_REMINDER
                }
              },
            )

            ChatOptionRow(
              icon = if (isUnread) Icons.Outlined.ChatBubbleOutline else Icons.Outlined.MarkChatUnread,
              label = if (isUnread) MioCopy.CHAT_OPTION_MARK_READ else MioCopy.CHAT_OPTION_MARK_UNREAD,
              modifier = Modifier.testTag("chat_option_mark_unread"),
              onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onToggleUnread(activeChat, isUnread)
                onDismiss()
              },
            )

            ChatOptionRow(
              icon = if (areMessagesMuted) Icons.AutoMirrored.Outlined.VolumeUp else Icons.AutoMirrored.Outlined.VolumeOff,
              label = if (areMessagesMuted) MioCopy.CHAT_OPTION_UNMUTE_MESSAGES else MioCopy.CHAT_OPTION_MUTE_MESSAGES,
              modifier = Modifier
                .onGloballyPositioned { coords ->
                  if (coords.isAttached) muteMessagesBoundsInRoot = coords.boundsInRoot()
                }
                .testTag("chat_option_mute_messages"),
              onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                if (areMessagesMuted) {
                  onUnmuteMessages(activeChat)
                  onDismiss()
                } else {
                  subTrayMode = ChatOptionSubTrayMode.MUTE_MESSAGES
                }
              },
            )

            ChatOptionRow(
              icon = if (areCallsMuted) Icons.Outlined.PhoneEnabled else Icons.Outlined.PhoneDisabled,
              label = if (areCallsMuted) MioCopy.CHAT_OPTION_UNMUTE_CALLS else MioCopy.CHAT_OPTION_MUTE_CALLS,
              modifier = Modifier
                .onGloballyPositioned { coords ->
                  if (coords.isAttached) muteCallsBoundsInRoot = coords.boundsInRoot()
                }
                .testTag("chat_option_mute_calls"),
              onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                if (areCallsMuted) {
                  onUnmuteCalls(activeChat)
                  onDismiss()
                } else {
                  subTrayMode = ChatOptionSubTrayMode.MUTE_CALLS
                }
              },
            )

            ChatOptionRow(
              icon = Icons.AutoMirrored.Outlined.CallMade,
              label = MioCopy.CHAT_OPTION_ADD_SHORTCUT,
              modifier = Modifier.testTag("chat_option_add_shortcut"),
              onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onAddShortcut(activeChat)
                onDismiss()
              },
            )

            HorizontalDivider(
              thickness = 0.75.dp,
              color = MioColors.ContextMenuGroupDivider,
              modifier = Modifier.padding(horizontal = MioSpacing.md, vertical = 4.dp),
            )

            ChatOptionRow(
              icon = Icons.Outlined.DeleteOutline,
              label = MioCopy.CHAT_OPTION_DELETE_CHAT,
              tint = MioColors.ContextMenuTextDestructive,
              modifier = Modifier.testTag("chat_option_delete_chat"),
              onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onDeleteChat(activeChat)
                onDismiss()
              },
            )
          }

          // When the 2nd floating duration tray is open, tapping anywhere on the
          // peeking primary tray returns cleanly without accidentally firing a row.
          if (isSubTrayExpanded) {
            Box(
              modifier = Modifier
                .matchParentSize()
                .pointerInput(Unit) {
                  detectTapGestures {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    subTrayMode = ChatOptionSubTrayMode.NONE
                  }
                }
                .testTag("chat_option_switch_to_primary"),
            )
          }
        }
      }
    }

    // TRAY 2: Overlapping Liquid Glass Duration Sub-Tray (matching Image 2 + " More " behavior)
    Box(
      modifier = Modifier
        .offset { IntOffset(tray2X.roundToInt(), tray2Y.roundToInt()) },
    ) {
      AnimatedVisibility(
        visible = visibleState.targetState && isSubTrayExpanded,
        enter = fadeIn(
          animationSpec = tween(
            durationMillis = MioMotion.overlayEnterMs,
            easing = FastOutSlowInEasing,
          ),
        ) + scaleIn(
          animationSpec = tween(
            durationMillis = MioMotion.overlayEnterMs,
            easing = FastOutSlowInEasing,
          ),
          initialScale = MioMotion.overlayInitialScale,
          transformOrigin = secondaryTransformOrigin,
        ),
        exit = fadeOut(
          animationSpec = tween(
            durationMillis = MioMotion.overlayExitMs,
            easing = FastOutLinearInEasing,
          ),
        ) + scaleOut(
          animationSpec = tween(
            durationMillis = MioMotion.overlayExitMs,
            easing = FastOutLinearInEasing,
          ),
          targetScale = MioMotion.overlayExitScale,
          transformOrigin = secondaryTransformOrigin,
        ),
      ) {
        val headerTitle = when (subTrayMode) {
          ChatOptionSubTrayMode.SET_REMINDER -> MioCopy.CHAT_OPTION_REMINDER_TITLE
          else -> MioCopy.CHAT_OPTION_MUTE_DURATION_TITLE
        }

        Box(
          modifier = Modifier
            .widthIn(max = MioLiquidPhysics.chatOptionDurationTrayWidthDp.dp)
            .fillMaxWidth()
            .onSizeChanged { secondaryTraySize = it }
            .shadow(
              elevation = 28.dp,
              shape = trayShape,
              ambientColor = Color.Black.copy(alpha = 0.80f),
              spotColor = Color.Black.copy(alpha = 0.65f),
            )
            .clip(trayShape)
            .pointerInput(Unit) {
              detectTapGestures {}
            }
            .drawWithContent {
              drawContent()
              drawLiquidGlassRoundedRim(
                cornerRadiusDp = MioRadii.contextMenu,
                activeHighlight = 0.35f,
              )
            }
            .testTag("chat_option_duration_tray"),
        ) {
          ChatOptionGlassBackdrop(
            traySize = secondaryTraySize,
            trayX = tray2X,
            trayY = tray2Y,
            rootOriginInRoot = rootOriginInRoot,
            backdropLayer = backdropLayer,
            backdropOriginInRoot = backdropOriginInRoot,
            glassTop = MioColors.ContextMenuSecondaryGlassTop,
            glassBottom = MioColors.ContextMenuSecondaryGlassBottom,
            modifier = Modifier.matchParentSize(),
          )

          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(vertical = MioSpacing.xs),
          ) {
            Text(
              text = headerTitle,
              style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                shadow = Shadow(
                  color = MioColors.ContextMenuTextShadow,
                  offset = Offset(0f, 1f),
                  blurRadius = 4f,
                ),
              ),
              color = MioColors.ContextMenuChevronMuted,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier
                .padding(horizontal = 18.dp, vertical = 10.dp)
                .testTag("chat_option_duration_title"),
            )

            HorizontalDivider(
              thickness = 0.75.dp,
              color = MioColors.ContextMenuGroupDivider,
              modifier = Modifier.padding(horizontal = MioSpacing.md),
            )

            if (subTrayMode == ChatOptionSubTrayMode.SET_REMINDER) {
              ChatReminderPreset.entries.forEachIndexed { index, preset ->
                if (index > 0) {
                  HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MioColors.ContextMenuInnerDivider,
                    modifier = Modifier.padding(horizontal = MioSpacing.md),
                  )
                }
                DurationOptionRow(
                  label = preset.label,
                  modifier = Modifier.testTag("chat_option_duration_${preset.name}"),
                  onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSetReminder(activeChat, preset)
                    onDismiss()
                  },
                )
              }
            } else {
              val isCalls = subTrayMode == ChatOptionSubTrayMode.MUTE_CALLS
              ChatMuteDuration.entries.forEachIndexed { index, duration ->
                if (index > 0) {
                  HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MioColors.ContextMenuInnerDivider,
                    modifier = Modifier.padding(horizontal = MioSpacing.md),
                  )
                }
                DurationOptionRow(
                  label = duration.label,
                  modifier = Modifier.testTag("chat_option_duration_${duration.name}"),
                  onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (isCalls) {
                      onMuteCalls(activeChat, duration)
                    } else {
                      onMuteMessages(activeChat, duration)
                    }
                    onDismiss()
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

@Composable
private fun ChatOptionGlassBackdrop(
  traySize: IntSize,
  trayX: Float,
  trayY: Float,
  rootOriginInRoot: Offset,
  backdropLayer: GraphicsLayer?,
  backdropOriginInRoot: Offset,
  glassTop: Color,
  glassBottom: Color,
  modifier: Modifier = Modifier,
) {
  Box(modifier = modifier) {
    if (
      backdropLayer != null &&
      backdropLayer.size.width > 0 &&
      backdropLayer.size.height > 0 &&
      traySize.width > 0 &&
      traySize.height > 0
    ) {
      val offsetInBackdropX = (rootOriginInRoot.x - backdropOriginInRoot.x) + trayX
      val offsetInBackdropY = (rootOriginInRoot.y - backdropOriginInRoot.y) + trayY
      Canvas(
        modifier = Modifier
          .matchParentSize()
          .liquidGlassLensShader(
            sizePx = traySize,
            focalX = 0.5f,
            focalY = 0.5f,
            magnification = MioLiquidPhysics.contextMenuMagnification,
            bezelDp = MioLiquidPhysics.contextMenuBezelDp.dp,
            refractionDp = MioLiquidPhysics.contextMenuRefractionDp.dp,
            dispersionDp = 0.dp,
            tirGlow = 0f,
            saturation = MioLiquidPhysics.contextMenuSaturation,
            verticalRefractScale = 1f,
            cornerRadiusDp = MioRadii.contextMenu,
            enabled = true,
          )
          .liquidGlassBackdropBlur(MioLiquidPhysics.contextMenuBackdropBlurDp.dp),
      ) {
        drawRect(MioColors.PureBlack)
        if (backdropLayer.size.width > 0 && backdropLayer.size.height > 0) {
          translate(left = -offsetInBackdropX, top = -offsetInBackdropY) {
            drawLayer(backdropLayer)
          }
        }
      }
    } else {
      Box(
        modifier = Modifier
          .matchParentSize()
          .background(MioColors.ContextMenuGlassFallback),
      )
    }

    Box(
      modifier = Modifier
        .matchParentSize()
        .background(
          Brush.verticalGradient(
            colors = listOf(glassTop, glassBottom),
          ),
        ),
    )
  }
}

@Composable
private fun ChatOptionRow(
  icon: ImageVector,
  label: String,
  tint: Color = MioColors.ContextMenuTextPrimary,
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
) {
  Row(
    modifier = modifier
      .fillMaxWidth()
      .heightIn(min = MioSpacing.minTouchTarget)
      .clickable(role = Role.Button, onClick = onClick)
      .padding(horizontal = 18.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = tint,
      modifier = Modifier.size(21.dp),
    )
    Spacer(Modifier.width(15.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.bodyLarge.copy(
        fontSize = 15.5.sp,
        fontWeight = FontWeight.Medium,
        shadow = Shadow(
          color = MioColors.ContextMenuTextShadow,
          offset = Offset(0f, 1f),
          blurRadius = 4f,
        ),
      ),
      color = tint,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun DurationOptionRow(
  label: String,
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
) {
  Row(
    modifier = modifier
      .fillMaxWidth()
      .heightIn(min = MioSpacing.minTouchTarget)
      .clickable(role = Role.Button, onClick = onClick)
      .padding(horizontal = 18.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodyLarge.copy(
        fontSize = 15.5.sp,
        fontWeight = FontWeight.Medium,
        shadow = Shadow(
          color = MioColors.ContextMenuTextShadow,
          offset = Offset(0f, 1f),
          blurRadius = 4f,
        ),
      ),
      color = MioColors.ContextMenuTextPrimary,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}
