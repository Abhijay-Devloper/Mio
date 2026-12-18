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
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.UnfoldMore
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
import androidx.compose.ui.graphics.painter.Painter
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.config.MioCopy
import com.example.data.model.ChatMessage
import com.example.ui.components.drawLiquidGlassRoundedRim
import com.example.ui.components.liquidGlassBackdropBlur
import com.example.ui.components.liquidGlassLensShader
import com.example.ui.theme.MioColors
import com.example.ui.theme.MioLiquidPhysics
import com.example.ui.theme.MioMotion
import com.example.ui.theme.MioRadii
import com.example.ui.theme.MioSpacing
import kotlin.math.roundToInt

/**
 * Computes a TransformOrigin within an overlay's local bounds (0f..1f) that points
 * directly toward an anchor coordinate (such as the selected message bubble center
 * or a trigger icon center).
 */
internal fun computeAnchoredTransformOrigin(
  anchorCenterInOverlaySpace: Offset,
  overlayLeft: Float,
  overlayTop: Float,
  overlayWidth: Int,
  overlayHeight: Int,
  fallback: TransformOrigin,
): TransformOrigin {
  if (overlayWidth <= 0 || overlayHeight <= 0) return fallback
  val fractionX = ((anchorCenterInOverlaySpace.x - overlayLeft) / overlayWidth.toFloat()).coerceIn(0f, 1f)
  val fractionY = ((anchorCenterInOverlaySpace.y - overlayTop) / overlayHeight.toFloat()).coerceIn(0f, 1f)
  return TransformOrigin(fractionX, fractionY)
}

private data class ContextMenuSnapshot(
  val message: ChatMessage,
  val isMine: Boolean,
  val anchorBoundsInRoot: Rect,
  val canReply: Boolean,
  val canEdit: Boolean,
  val copyText: String,
  val canReport: Boolean,
  val canDeleteForEveryone: Boolean,
)

/**
 * Floating Realme UI-style crystal-clear liquid glass message context menu.
 * Anchored beside the selected message bubble, clamped inside screen safe areas,
 * enters and dismisses with a crisp non-bouncy Anchored Scale + Fade transition
 * pivoted from the selected message bubble (and trigger row for " More ").
 */
@Composable
fun MessageContextMenuOverlay(
  visible: Boolean,
  message: ChatMessage?,
  isMine: Boolean,
  anchorBoundsInRoot: Rect,
  canReply: Boolean,
  canEdit: Boolean,
  copyText: String,
  canReport: Boolean,
  canDeleteForEveryone: Boolean,
  backdropLayer: GraphicsLayer?,
  backdropOriginInRoot: Offset,
  onReply: (ChatMessage) -> Unit,
  onEdit: (ChatMessage) -> Unit,
  onCopyText: (String) -> Unit,
  onSelectMessage: (ChatMessage) -> Unit,
  onReportExcerpt: (String) -> Unit,
  onDeleteForMe: (ChatMessage) -> Unit,
  onDeleteForEveryone: (ChatMessage) -> Unit,
  onDismiss: () -> Unit,
  onActiveStateChanged: (Boolean) -> Unit,
) {
  val isRequestedVisible = visible && message != null
  var snapshot by remember { mutableStateOf<ContextMenuSnapshot?>(null) }
  val visibleState = remember { MutableTransitionState(false) }

  if (isRequestedVisible && message != null) {
    val latest = ContextMenuSnapshot(
      message = message,
      isMine = isMine,
      anchorBoundsInRoot = anchorBoundsInRoot,
      canReply = canReply,
      canEdit = canEdit,
      copyText = copyText,
      canReport = canReport,
      canDeleteForEveryone = canDeleteForEveryone,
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
  val activeMsg = activeSnapshot.message
  val activeIsMine = activeSnapshot.isMine
  val activeAnchorBounds = activeSnapshot.anchorBoundsInRoot
  val activeCanReply = activeSnapshot.canReply
  val activeCanEdit = activeSnapshot.canEdit
  val activeCopyText = activeSnapshot.copyText
  val activeCanReport = activeSnapshot.canReport
  val activeCanDeleteForEveryone = activeSnapshot.canDeleteForEveryone

  BackHandler(enabled = isRequestedVisible) {
    onDismiss()
  }

  val density = LocalDensity.current
  val haptic = LocalHapticFeedback.current

  var rootSize by remember { mutableStateOf(IntSize.Zero) }
  var rootOriginInRoot by remember { mutableStateOf(Offset.Zero) }
  var primaryTraySize by remember(activeMsg.id) { mutableStateOf(IntSize.Zero) }
  var secondaryTraySize by remember(activeMsg.id) { mutableStateOf(IntSize.Zero) }
  var moreTriggerBoundsInRoot by remember(activeMsg.id) { mutableStateOf(Rect.Zero) }
  var isMoreExpanded by remember(activeMsg.id) { mutableStateOf(false) }
  var dragOffset by remember(activeMsg.id) { mutableStateOf(Offset.Zero) }
  var isDraggingHandle by remember(activeMsg.id) { mutableStateOf(false) }

  val moreProgress by animateFloatAsState(
    targetValue = if (isMoreExpanded) 1f else 0f,
    animationSpec = tween(
      durationMillis = if (isMoreExpanded) MioMotion.overlayEnterMs else MioMotion.overlayExitMs,
      easing = if (isMoreExpanded) FastOutSlowInEasing else FastOutLinearInEasing,
    ),
    label = "ContextMenuMoreCardShift",
  )

  val handleGlow by animateFloatAsState(
    targetValue = if (isDraggingHandle) 1f else 0f,
    animationSpec = tween(MioMotion.fastMs),
    label = "ContextMenuHandleGlow",
  )

  val topSafePx = WindowInsets.statusBars.getTop(density).toFloat()
  val bottomSafePx = WindowInsets.navigationBars.exclude(WindowInsets.ime).getBottom(density).toFloat()
  val marginPx = with(density) { MioLiquidPhysics.contextMenuScreenMarginDp.dp.toPx() }
  val anchorGapPx = with(density) { MioLiquidPhysics.contextMenuAnchorGapDp.dp.toPx() }
  val minPeekAboveMorePx = with(density) { 104.dp.toPx() }
  val moreAnchorOverlapPx = with(density) { 64.dp.toPx() }

  val minX = marginPx
  val maxX = (rootSize.width - primaryTraySize.width - marginPx).coerceAtLeast(minX)
  val minY = topSafePx + marginPx
  val maxY = (rootSize.height - primaryTraySize.height - bottomSafePx - marginPx).coerceAtLeast(minY)

  val anchorLeft = activeAnchorBounds.left - rootOriginInRoot.x
  val anchorRight = activeAnchorBounds.right - rootOriginInRoot.x
  val anchorTop = activeAnchorBounds.top - rootOriginInRoot.y
  val anchorBottom = activeAnchorBounds.bottom - rootOriginInRoot.y
  val anchorCenterInOverlay = Offset(
    x = (anchorLeft + anchorRight) * 0.5f,
    y = (anchorTop + anchorBottom) * 0.5f,
  )

  val baseX = if (rootSize.width > 0 && primaryTraySize.width > 0) {
    val preferredX = if (activeAnchorBounds.width > 0f) {
      if (activeIsMine) anchorRight - primaryTraySize.width else anchorLeft
    } else {
      (rootSize.width - primaryTraySize.width) * 0.5f
    }
    preferredX.coerceIn(minX, maxX)
  } else {
    marginPx
  }

  val baseY = if (rootSize.height > 0 && primaryTraySize.height > 0) {
    val preferredY = if (activeAnchorBounds.height > 0f) {
      val belowY = anchorBottom + anchorGapPx
      val aboveY = anchorTop - primaryTraySize.height - anchorGapPx
      when {
        belowY <= maxY -> belowY
        aboveY >= minY -> aboveY
        else -> belowY.coerceIn(minY, maxY)
      }
    } else {
      (rootSize.height - primaryTraySize.height) * 0.5f
    }
    preferredY.coerceIn(minY, maxY)
  } else {
    minY
  }

  val trayX = (baseX + dragOffset.x).coerceIn(minX, maxX)
  val baseTrayY = (baseY + dragOffset.y).coerceIn(minY, maxY)

  // When the stacked " More " card expands, ensure it stays within bottom safe area and
  // gently lifts the primary card upward if needed so the upper portion of the primary
  // card always remains peeking above the " More " card for one-tap return.
  val estSecondaryHeight = if (secondaryTraySize.height > 0) {
    secondaryTraySize.height.toFloat()
  } else {
    with(density) { 176.dp.toPx() }
  }
  val maxSecondaryY = (rootSize.height - estSecondaryHeight - bottomSafePx - marginPx).coerceAtLeast(minY)
  val idealSecondaryY = (baseTrayY + (primaryTraySize.height - moreAnchorOverlapPx).coerceAtLeast(minPeekAboveMorePx))
    .coerceIn(minY, maxSecondaryY)
  val neededUpwardLiftPx = ((baseTrayY + minPeekAboveMorePx) - idealSecondaryY).coerceAtLeast(0f)
  val tray1Y = (baseTrayY - neededUpwardLiftPx * moreProgress).coerceIn(minY, maxY)
  val tray2Y = (tray1Y + (primaryTraySize.height - moreAnchorOverlapPx).coerceAtLeast(minPeekAboveMorePx))
    .coerceIn(minY, maxSecondaryY)

  val trayShape = RoundedCornerShape(MioRadii.contextMenu)
  val fallbackOrigin = TransformOrigin(if (activeIsMine) 0.85f else 0.15f, 0f)
  val primaryTransformOrigin = if (activeAnchorBounds.width > 0f && activeAnchorBounds.height > 0f) {
    computeAnchoredTransformOrigin(
      anchorCenterInOverlaySpace = anchorCenterInOverlay,
      overlayLeft = trayX,
      overlayTop = tray1Y,
      overlayWidth = primaryTraySize.width,
      overlayHeight = primaryTraySize.height,
      fallback = fallbackOrigin,
    )
  } else {
    fallbackOrigin
  }

  val moreCardTransformOrigin = if (moreTriggerBoundsInRoot.width > 0f && secondaryTraySize.width > 0) {
    val triggerCenterInOverlay = Offset(
      x = moreTriggerBoundsInRoot.center.x - rootOriginInRoot.x,
      y = moreTriggerBoundsInRoot.center.y - rootOriginInRoot.y,
    )
    val origin = computeAnchoredTransformOrigin(
      anchorCenterInOverlaySpace = triggerCenterInOverlay,
      overlayLeft = trayX,
      overlayTop = tray2Y,
      overlayWidth = secondaryTraySize.width,
      overlayHeight = secondaryTraySize.height,
      fallback = TransformOrigin(0.5f, 0f),
    )
    TransformOrigin(origin.pivotFractionX, 0f)
  } else {
    TransformOrigin(0.5f, 0f)
  }

  val scrimAlpha by animateFloatAsState(
    targetValue = if (visibleState.targetState) MioColors.ContextMenuScrim.alpha else 0f,
    animationSpec = tween(
      durationMillis = if (visibleState.targetState) MioMotion.overlayEnterMs else MioMotion.overlayExitMs,
      easing = if (visibleState.targetState) FastOutSlowInEasing else FastOutLinearInEasing,
    ),
    label = "ContextMenuScrimAlpha",
  )

  val primaryDimAlpha = 1f - 0.54f * moreProgress
  val primaryDimScale = (1f - 0.035f * moreProgress) + if (isDraggingHandle) 0.015f else 0f

  val enterAnim = fadeIn(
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
  )
  val exitAnim = fadeOut(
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
  )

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
      .pointerInput(isRequestedVisible) {
        if (!isRequestedVisible) return@pointerInput
        detectTapGestures { onDismiss() }
      }
      .testTag("context_menu_scrim"),
  ) {
    // CARD 1: Primary Floating Liquid Glass Tray (offset outside AnimatedVisibility so pivot stays local)
    Box(
      modifier = Modifier
        .offset { IntOffset(trayX.roundToInt(), tray1Y.roundToInt()) },
    ) {
      AnimatedVisibility(
        visibleState = visibleState,
        enter = enterAnim,
        exit = exitAnim,
      ) {
        Box(
          modifier = Modifier
            .widthIn(max = MioLiquidPhysics.contextMenuWidthDp.dp)
            .fillMaxWidth()
            .onSizeChanged { primaryTraySize = it }
            .graphicsLayer {
              alpha = primaryDimAlpha
              scaleX = primaryDimScale
              scaleY = primaryDimScale
              transformOrigin = primaryTransformOrigin
            }
            .shadow(
              elevation = 20.dp * primaryDimAlpha,
              shape = trayShape,
              ambientColor = Color.Black.copy(alpha = 0.70f),
              spotColor = Color.Black.copy(alpha = 0.55f),
            )
            .clip(trayShape)
            .pointerInput(Unit) {
              // Consume background taps on the tray surface so tapping dividers doesn't dismiss
              detectTapGestures {}
            }
            .drawWithContent {
              drawContent()
              drawLiquidGlassRoundedRim(
                cornerRadiusDp = MioRadii.contextMenu,
                activeHighlight = handleGlow,
              )
            }
            .testTag("message_context_menu_tray"),
        ) {
          LiquidGlassCardBackdrop(
            traySize = primaryTraySize,
            trayX = trayX,
            trayY = tray1Y,
            rootOriginInRoot = rootOriginInRoot,
            backdropLayer = backdropLayer,
            backdropOriginInRoot = backdropOriginInRoot,
            glassTop = MioColors.ContextMenuGlassTop,
            glassBottom = MioColors.ContextMenuGlassBottom,
            modifier = Modifier.matchParentSize(),
          )

          Column(
            modifier = Modifier.fillMaxWidth(),
          ) {
            // Top "..." hold-and-swipe drag handle
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .height(MioLiquidPhysics.contextMenuDragHandleHeightDp.dp)
                .semantics {
                  contentDescription = MioCopy.CONTEXT_MENU_DRAG_HANDLE_DESC
                }
                .pointerInput(activeMsg.id, minX, maxX, minY, maxY, baseX, baseY) {
                  detectDragGestures(
                    onDragStart = {
                      isDraggingHandle = true
                      haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    },
                    onDragEnd = {
                      isDraggingHandle = false
                    },
                    onDragCancel = {
                      isDraggingHandle = false
                    },
                    onDrag = { change, dragAmount ->
                      change.consume()
                      val nextX = (dragOffset.x + dragAmount.x).coerceIn(minX - baseX, maxX - baseX)
                      val nextY = (dragOffset.y + dragAmount.y).coerceIn(minY - baseY, maxY - baseY)
                      dragOffset = Offset(nextX, nextY)
                    },
                  )
                }
                .testTag("context_menu_drag_handle"),
              contentAlignment = Alignment.Center,
            ) {
              Row(
                horizontalArrangement = Arrangement.spacedBy(MioLiquidPhysics.contextMenuDragDotGapDp.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                val dotColor = if (isDraggingHandle) {
                  MioColors.ContextMenuDragDotsActive
                } else {
                  MioColors.ContextMenuDragDots
                }
                repeat(3) {
                  Box(
                    modifier = Modifier
                      .size(MioLiquidPhysics.contextMenuDragDotSizeDp.dp)
                      .clip(CircleShape)
                      .background(dotColor),
                  )
                }
              }
            }

            var renderedPrimaryCount = 0

            if (activeCanReply) {
              ContextMenuActionRow(
                icon = Icons.AutoMirrored.Outlined.Reply,
                label = MioCopy.CONTEXT_MENU_REPLY,
                modifier = Modifier.testTag("context_menu_action_reply"),
                onClick = {
                  onReply(activeMsg)
                  onDismiss()
                },
              )
              renderedPrimaryCount++
            }

            if (activeCanEdit) {
              if (renderedPrimaryCount > 0) ContextMenuInnerDivider()
              ContextMenuActionRow(
                icon = Icons.Outlined.Edit,
                label = MioCopy.EDIT_MESSAGE_ACTION,
                modifier = Modifier.testTag("action_edit_message"),
                onClick = {
                  onEdit(activeMsg)
                  onDismiss()
                },
              )
              renderedPrimaryCount++
            }

            if (activeCopyText.isNotBlank()) {
              if (renderedPrimaryCount > 0) ContextMenuInnerDivider()
              ContextMenuActionRow(
                painter = painterResource(R.drawable.ic_copy_text),
                label = MioCopy.CONTEXT_MENU_COPY,
                modifier = Modifier.testTag("context_menu_action_copy"),
                onClick = {
                  onCopyText(activeCopyText)
                  onDismiss()
                },
              )
              renderedPrimaryCount++
            }

            if (renderedPrimaryCount > 0) ContextMenuInnerDivider()
            ContextMenuActionRow(
              icon = Icons.Outlined.DeleteOutline,
              label = MioCopy.CONTEXT_MENU_DELETE_FOR_ME,
              tint = MioColors.ContextMenuTextDestructive,
              modifier = Modifier.testTag("context_menu_action_delete_me"),
              onClick = {
                onDeleteForMe(activeMsg)
                onDismiss()
              },
            )
            renderedPrimaryCount++

            if (activeCanDeleteForEveryone) {
              ContextMenuInnerDivider()
              ContextMenuActionRow(
                icon = Icons.Outlined.DeleteOutline,
                label = MioCopy.CONTEXT_MENU_DELETE_FOR_EVERYONE,
                tint = MioColors.ContextMenuTextDestructive,
                modifier = Modifier.testTag("context_menu_action_delete_everyone"),
                onClick = {
                  onDeleteForEveryone(activeMsg)
                  onDismiss()
                },
              )
            }

            HorizontalDivider(
              thickness = 1.dp,
              color = MioColors.ContextMenuGroupDivider,
            )

            // " More " trigger row at bottom of Primary Card
            ContextMenuMoreRow(
              isHighlighted = false,
              modifier = Modifier
                .onGloballyPositioned { coords ->
                  if (coords.isAttached) {
                    moreTriggerBoundsInRoot = coords.boundsInRoot()
                  }
                }
                .clickable(role = Role.Button) {
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  isMoreExpanded = true
                }
                .testTag("context_menu_more_features"),
            )
          }

          // When " More " is open, the entire peeking previous floating bar acts as a button
          // to switch back without clicking the underlying options.
          if (isMoreExpanded) {
            Box(
              modifier = Modifier
                .matchParentSize()
                .pointerInput(Unit) {
                  detectTapGestures {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    isMoreExpanded = false
                  }
                }
                .testTag("context_menu_switch_to_primary"),
            )
          }
        }
      }
    }

    // CARD 2: Stacked " More " Liquid Glass Overlay Card (anchored to " More " trigger row, no bounce/slide)
    Box(
      modifier = Modifier
        .offset { IntOffset(trayX.roundToInt(), tray2Y.roundToInt()) },
    ) {
      AnimatedVisibility(
        visible = visibleState.targetState && isMoreExpanded,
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
          transformOrigin = moreCardTransformOrigin,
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
          transformOrigin = moreCardTransformOrigin,
        ),
      ) {
        Box(
          modifier = Modifier
            .widthIn(max = MioLiquidPhysics.contextMenuWidthDp.dp)
            .fillMaxWidth()
            .onSizeChanged { secondaryTraySize = it }
            .shadow(
              elevation = 24.dp,
              shape = trayShape,
              ambientColor = Color.Black.copy(alpha = 0.78f),
              spotColor = Color.Black.copy(alpha = 0.60f),
            )
            .clip(trayShape)
            .pointerInput(Unit) {
              detectTapGestures {}
            }
            .drawWithContent {
              drawContent()
              drawLiquidGlassRoundedRim(
                cornerRadiusDp = MioRadii.contextMenu,
                activeHighlight = handleGlow,
              )
            }
            .testTag("message_context_menu_more_tray"),
        ) {
          LiquidGlassCardBackdrop(
            traySize = secondaryTraySize,
            trayX = trayX,
            trayY = tray2Y,
            rootOriginInRoot = rootOriginInRoot,
            backdropLayer = backdropLayer,
            backdropOriginInRoot = backdropOriginInRoot,
            glassTop = MioColors.ContextMenuSecondaryGlassTop,
            glassBottom = MioColors.ContextMenuSecondaryGlassBottom,
            modifier = Modifier.matchParentSize(),
          )

          Column(modifier = Modifier.fillMaxWidth()) {
            // Top header row on Card 2 matching the video (" More " with active chevrons)
            ContextMenuMoreRow(
              isHighlighted = true,
              modifier = Modifier
                .clickable(role = Role.Button) {
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  isMoreExpanded = false
                }
                .testTag("context_menu_more_header_collapse"),
            )

            ContextMenuInnerDivider()

            ContextMenuActionRow(
              icon = Icons.Outlined.CheckCircle,
              label = MioCopy.CONTEXT_MENU_SELECT,
              modifier = Modifier.testTag("context_menu_action_select"),
              onClick = {
                onSelectMessage(activeMsg)
                onDismiss()
              },
            )

            if (activeCanReport) {
              ContextMenuInnerDivider()
              ContextMenuActionRow(
                icon = Icons.Outlined.Shield,
                label = MioCopy.CONTEXT_MENU_REPORT,
                tint = MioColors.ContextMenuTextDestructive,
                modifier = Modifier.testTag("context_menu_action_report"),
                onClick = {
                  onReportExcerpt(activeCopyText)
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

@Composable
private fun LiquidGlassCardBackdrop(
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
      val trayOffsetInBackdropX = (rootOriginInRoot.x - backdropOriginInRoot.x) + trayX
      val trayOffsetInBackdropY = (rootOriginInRoot.y - backdropOriginInRoot.y) + trayY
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
          translate(left = -trayOffsetInBackdropX, top = -trayOffsetInBackdropY) {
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
            colors = listOf(glassTop, glassBottom)
          )
        ),
    )
  }
}

@Composable
private fun ContextMenuMoreRow(
  isHighlighted: Boolean,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier = modifier
      .fillMaxWidth()
      .heightIn(min = MioSpacing.minTouchTarget)
      .padding(horizontal = MioSpacing.md, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = Icons.Outlined.MoreVert,
      contentDescription = null,
      tint = MioColors.ContextMenuTextPrimary,
      modifier = Modifier.size(20.dp),
    )
    Spacer(Modifier.width(14.dp))
    Text(
      text = MioCopy.CONTEXT_MENU_MORE_FEATURES,
      style = MaterialTheme.typography.bodyLarge.copy(
        fontSize = 15.sp,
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
      modifier = Modifier.weight(1f),
    )
    Spacer(Modifier.width(MioSpacing.xs))
    Icon(
      imageVector = Icons.Outlined.UnfoldMore,
      contentDescription = MioCopy.CONTEXT_MENU_MORE_FEATURES,
      tint = if (isHighlighted) MioColors.RoseAccent else MioColors.ContextMenuChevronMuted,
      modifier = Modifier.size(18.dp),
    )
  }
}

@Composable
private fun ContextMenuActionRow(
  icon: ImageVector? = null,
  painter: Painter? = null,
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
      .padding(horizontal = MioSpacing.md, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (painter != null) {
      Icon(
        painter = painter,
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(20.dp),
      )
    } else if (icon != null) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(20.dp),
      )
    }
    Spacer(Modifier.width(14.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.bodyLarge.copy(
        fontSize = 15.sp,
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
private fun ContextMenuInnerDivider() {
  HorizontalDivider(
    thickness = 0.5.dp,
    color = MioColors.ContextMenuInnerDivider,
    modifier = Modifier.padding(horizontal = MioSpacing.md),
  )
}
