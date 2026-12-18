package com.example.ui.chats

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Fastfood
import androidx.compose.material.icons.outlined.Flight
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SentimentSatisfied
import androidx.compose.material.icons.outlined.SportsSoccer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.SolidColor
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.config.EmojiCatalog
import com.example.core.config.EmojiCategory
import com.example.core.config.MioConstants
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
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private data class ReactionOverlaySnapshot(
  val message: ChatMessage,
  val isMine: Boolean,
  val myUid: String,
  val anchorBoundsInRoot: Rect,
)

/**
 * Floating crystal-clear liquid glass reaction pill triggered on double-tap.
 * Supports:
 * - 6 customizable favorite emojis + '+' button to expand full system emoji tray
 * - '+' transitions into Pencil button when expanded to edit the 6 favorite slots
 * - Search bar + 6 category bottom icons for instant reachability
 * - Crisp non-bouncy Anchored Scale + Fade transitions pivoted from the selected message
 *   bubble (pill) and the '+' / Pencil trigger icon (expanded tray).
 */
@Composable
fun ReactionPickerOverlay(
  visible: Boolean,
  message: ChatMessage?,
  isMine: Boolean,
  myUid: String,
  anchorBoundsInRoot: Rect,
  favoriteEmojis: List<String>,
  backdropLayer: GraphicsLayer?,
  backdropOriginInRoot: Offset,
  onSelectEmoji: (ChatMessage, String) -> Unit,
  onUpdateFavoriteEmojis: (List<String>) -> Unit,
  onDismiss: () -> Unit,
  onActiveStateChanged: (Boolean) -> Unit,
) {
  val isRequestedVisible = visible && message != null
  var snapshot by remember { mutableStateOf<ReactionOverlaySnapshot?>(null) }
  val visibleState = remember { MutableTransitionState(false) }

  if (isRequestedVisible && message != null) {
    val latest = ReactionOverlaySnapshot(
      message = message,
      isMine = isMine,
      myUid = myUid,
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
  val activeMsg = activeSnapshot.message
  val activeIsMine = activeSnapshot.isMine
  val activeMyUid = activeSnapshot.myUid
  val activeAnchorBounds = activeSnapshot.anchorBoundsInRoot

  val density = LocalDensity.current
  val haptic = LocalHapticFeedback.current
  val scope = rememberCoroutineScope()

  var isExpanded by remember(activeMsg.id) { mutableStateOf(false) }
  var isEditingFavorites by remember(activeMsg.id) { mutableStateOf(false) }
  var selectedEditSlotIndex by remember(activeMsg.id) { mutableStateOf<Int?>(null) }
  var searchQuery by remember(activeMsg.id) { mutableStateOf("") }
  var dragOffset by remember(activeMsg.id) { mutableStateOf(Offset.Zero) }
  var isDraggingHandle by remember(activeMsg.id) { mutableStateOf(false) }

  BackHandler(enabled = isRequestedVisible) {
    when {
      isEditingFavorites -> {
        isEditingFavorites = false
        selectedEditSlotIndex = null
      }
      isExpanded -> {
        isExpanded = false
        searchQuery = ""
      }
      else -> onDismiss()
    }
  }

  val normalizedFavorites = remember(favoriteEmojis) {
    val clean = favoriteEmojis.map { it.trim() }.filter { it.isNotEmpty() }
    if (clean.size >= 6) clean.take(6) else MioConstants.DEFAULT_REACTION_PILL_EMOJIS
  }

  var rootSize by remember { mutableStateOf(IntSize.Zero) }
  var rootOriginInRoot by remember { mutableStateOf(Offset.Zero) }
  var pillSize by remember(activeMsg.id) { mutableStateOf(IntSize.Zero) }
  var traySize by remember(activeMsg.id) { mutableStateOf(IntSize.Zero) }
  var actionButtonBoundsInRoot by remember(activeMsg.id) { mutableStateOf(Rect.Zero) }

  val topSafePx = WindowInsets.statusBars.getTop(density).toFloat()
  val bottomSafePx = WindowInsets.navigationBars.exclude(WindowInsets.ime).getBottom(density).toFloat()
  val marginPx = with(density) { MioLiquidPhysics.contextMenuScreenMarginDp.dp.toPx() }
  val gapPx = with(density) { MioLiquidPhysics.reactionTrayGapDp.dp.toPx() }
  val estTrayWidthPx = with(density) { MioLiquidPhysics.reactionTrayWidthDp.dp.toPx() }
  val estTrayHeightPx = with(density) { MioLiquidPhysics.reactionTrayHeightDp.dp.toPx() }
  val estPillHeightPx = with(density) { MioLiquidPhysics.reactionPillHeightDp.dp.toPx() }

  val minX = marginPx
  val minY = topSafePx + marginPx
  val maxPillX = (rootSize.width - pillSize.width - marginPx).coerceAtLeast(minX)
  val maxPillY = (rootSize.height - pillSize.height - bottomSafePx - marginPx).coerceAtLeast(minY)

  val anchorLeft = activeAnchorBounds.left - rootOriginInRoot.x
  val anchorRight = activeAnchorBounds.right - rootOriginInRoot.x
  val anchorTop = activeAnchorBounds.top - rootOriginInRoot.y
  val anchorBottom = activeAnchorBounds.bottom - rootOriginInRoot.y
  val anchorCenterInOverlay = Offset(
    x = (anchorLeft + anchorRight) * 0.5f,
    y = (anchorTop + anchorBottom) * 0.5f,
  )

  val basePillX = if (rootSize.width > 0 && pillSize.width > 0) {
    val preferred = if (activeAnchorBounds.width > 0f) {
      if (activeIsMine) anchorRight - pillSize.width else anchorLeft
    } else {
      (rootSize.width - pillSize.width) * 0.5f
    }
    preferred.coerceIn(minX, maxPillX)
  } else {
    marginPx
  }

  val basePillY = if (rootSize.height > 0 && pillSize.height > 0) {
    val preferred = if (activeAnchorBounds.height > 0f) {
      val above = anchorTop - pillSize.height - gapPx
      val below = anchorBottom + gapPx
      if (above >= minY) above else below
    } else {
      (rootSize.height - pillSize.height) * 0.4f
    }
    preferred.coerceIn(minY, maxPillY)
  } else {
    minY
  }

  val actualPillHeight = if (pillSize.height > 0) pillSize.height.toFloat() else estPillHeightPx
  val actualTrayWidth = if (traySize.width > 0) traySize.width.toFloat() else estTrayWidthPx
  val actualTrayHeight = if (traySize.height > 0) traySize.height.toFloat() else estTrayHeightPx

  val maxTrayX = (rootSize.width - actualTrayWidth - marginPx).coerceAtLeast(minX)
  val maxCombinedPillY = (rootSize.height - actualPillHeight - gapPx - actualTrayHeight - bottomSafePx - marginPx)
    .coerceAtLeast(minY)

  val expandedProgress by animateFloatAsState(
    targetValue = if (isExpanded) 1f else 0f,
    animationSpec = tween(
      durationMillis = if (isExpanded) MioMotion.overlayEnterMs else MioMotion.overlayExitMs,
      easing = if (isExpanded) FastOutSlowInEasing else FastOutLinearInEasing,
    ),
    label = "ReactionTrayLift",
  )

  val rawPillY = (basePillY + dragOffset.y).coerceIn(minY, maxPillY)
  val adjustedPillY = if (rawPillY > maxCombinedPillY) {
    rawPillY - (rawPillY - maxCombinedPillY) * expandedProgress
  } else {
    rawPillY
  }.coerceIn(minY, maxPillY)

  val pillX = (basePillX + dragOffset.x).coerceIn(minX, maxPillX)
  val trayX = (if (activeIsMine) (pillX + pillSize.width - actualTrayWidth) else pillX)
    .coerceIn(minX, maxTrayX)
  val trayY = (adjustedPillY + actualPillHeight + gapPx)
    .coerceIn(minY, (rootSize.height - actualTrayHeight - bottomSafePx - marginPx).coerceAtLeast(minY))

  val pillFallbackOrigin = TransformOrigin(if (activeIsMine) 0.85f else 0.15f, 1f)
  val pillTransformOrigin = if (activeAnchorBounds.width > 0f && activeAnchorBounds.height > 0f) {
    computeAnchoredTransformOrigin(
      anchorCenterInOverlaySpace = anchorCenterInOverlay,
      overlayLeft = pillX,
      overlayTop = adjustedPillY,
      overlayWidth = pillSize.width,
      overlayHeight = pillSize.height,
      fallback = pillFallbackOrigin,
    )
  } else {
    pillFallbackOrigin
  }

  val trayFallbackOrigin = TransformOrigin(if (activeIsMine) 0.88f else 0.78f, 0f)
  val trayTransformOrigin = if (actionButtonBoundsInRoot.width > 0f && traySize.width > 0) {
    val triggerCenterInOverlay = Offset(
      x = actionButtonBoundsInRoot.center.x - rootOriginInRoot.x,
      y = actionButtonBoundsInRoot.center.y - rootOriginInRoot.y,
    )
    val origin = computeAnchoredTransformOrigin(
      anchorCenterInOverlaySpace = triggerCenterInOverlay,
      overlayLeft = trayX,
      overlayTop = trayY,
      overlayWidth = traySize.width,
      overlayHeight = traySize.height,
      fallback = trayFallbackOrigin,
    )
    TransformOrigin(origin.pivotFractionX, 0f)
  } else {
    trayFallbackOrigin
  }

  val scrimAlpha by animateFloatAsState(
    targetValue = if (visibleState.targetState) MioColors.ContextMenuScrim.alpha else 0f,
    animationSpec = tween(
      durationMillis = if (visibleState.targetState) MioMotion.overlayEnterMs else MioMotion.overlayExitMs,
      easing = if (visibleState.targetState) FastOutSlowInEasing else FastOutLinearInEasing,
    ),
    label = "ReactionScrimAlpha",
  )

  val handleGlow by animateFloatAsState(
    targetValue = if (isDraggingHandle) 1f else 0f,
    animationSpec = tween(MioMotion.fastMs),
    label = "ReactionHandleGlow",
  )

  val myCurrentReaction = activeMsg.reactions[activeMyUid]
  val pillShape = RoundedCornerShape(MioRadii.pill)
  val trayShape = RoundedCornerShape(MioRadii.contextMenu)

  val gridState = rememberLazyGridState()
  val filteredEmojis = remember(searchQuery) { EmojiCatalog.search(searchQuery) }
  var selectedCategory by remember(activeMsg.id) { mutableStateOf(EmojiCategory.SMILEYS) }

  val visibleCategory by remember(filteredEmojis) {
    derivedStateOf {
      val firstIdx = gridState.firstVisibleItemIndex
      filteredEmojis.getOrNull(firstIdx)?.category ?: selectedCategory
    }
  }
  LaunchedEffect(visibleCategory, searchQuery) {
    if (searchQuery.isBlank()) {
      selectedCategory = visibleCategory
    }
  }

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
      .testTag("reaction_picker_scrim"),
  ) {
    // 1. Crystal-Clear Liquid Glass Reaction Pill (offset outside AnimatedVisibility so pivot stays local)
    Box(
      modifier = Modifier
        .offset { IntOffset(pillX.roundToInt(), adjustedPillY.roundToInt()) },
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
          transformOrigin = pillTransformOrigin,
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
          transformOrigin = pillTransformOrigin,
        ),
      ) {
        Box(
          modifier = Modifier
            .onSizeChanged { pillSize = it }
            .shadow(
              elevation = 18.dp,
              shape = pillShape,
              ambientColor = Color.Black.copy(alpha = 0.72f),
              spotColor = Color.Black.copy(alpha = 0.55f),
            )
            .clip(pillShape)
            .pointerInput(Unit) {
              detectTapGestures {}
            }
            .drawWithContent {
              drawContent()
              drawLiquidGlassRoundedRim(
                cornerRadiusDp = (MioLiquidPhysics.reactionPillHeightDp * 0.5f).dp,
              )
            }
            .testTag("reaction_pill_tray"),
        ) {
          LiquidGlassReactionBackdrop(
            sizePx = pillSize,
            xPx = pillX,
            yPx = adjustedPillY,
            cornerRadiusDp = null,
            rootOriginInRoot = rootOriginInRoot,
            backdropLayer = backdropLayer,
            backdropOriginInRoot = backdropOriginInRoot,
            glassTop = MioColors.ContextMenuGlassTop,
            glassBottom = MioColors.ContextMenuGlassBottom,
            modifier = Modifier.matchParentSize(),
          )

          Row(
            modifier = Modifier
              .height(MioLiquidPhysics.reactionPillHeightDp.dp)
              .padding(horizontal = MioLiquidPhysics.reactionPillHorizontalPadDp.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            normalizedFavorites.forEachIndexed { index, emoji ->
              val isCurrentReaction = !isEditingFavorites && myCurrentReaction == emoji
              val isSlotTarget = isEditingFavorites && selectedEditSlotIndex == index
              val hasOtherSlotSelected = isEditingFavorites && selectedEditSlotIndex != null && selectedEditSlotIndex != index

              val slotScale by animateFloatAsState(
                targetValue = when {
                  isSlotTarget -> 1.26f
                  isEditingFavorites && !hasOtherSlotSelected -> 1.15f
                  isEditingFavorites && hasOtherSlotSelected -> 1.06f
                  else -> 1f
                },
                animationSpec = tween(durationMillis = MioMotion.fastMs, easing = FastOutSlowInEasing),
                label = "ReactionSlotScale_$index",
              )
              val slotLiftDp by animateDpAsState(
                targetValue = when {
                  isSlotTarget -> (-3).dp
                  isEditingFavorites -> (-1.5).dp
                  else -> 0.dp
                },
                animationSpec = tween(durationMillis = MioMotion.fastMs, easing = FastOutSlowInEasing),
                label = "ReactionSlotLift_$index",
              )

              Box(
                modifier = Modifier
                  .size(40.dp)
                  .offset(y = slotLiftDp)
                  .graphicsLayer {
                    scaleX = slotScale
                    scaleY = slotScale
                    alpha = if (hasOtherSlotSelected) 0.76f else 1f
                  }
                  .clip(CircleShape)
                  .then(
                    when {
                      isSlotTarget -> Modifier
                        .background(MioColors.ReactionEditSlotBg)
                        .border(1.5.dp, MioColors.RoseAccent, CircleShape)
                      isEditingFavorites -> Modifier
                        .background(MioColors.ReactionEditSlotBg)
                        .border(1.dp, MioColors.ReactionEditSlotBorder, CircleShape)
                      isCurrentReaction -> Modifier.background(MioColors.ReactionActiveSlotBg)
                      else -> Modifier
                    }
                  )
                  .clickable(role = Role.Button) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (isEditingFavorites) {
                      selectedEditSlotIndex = if (selectedEditSlotIndex == index) null else index
                    } else {
                      onSelectEmoji(activeMsg, emoji)
                      onDismiss()
                    }
                  }
                  .testTag("reaction_pill_emoji_$index"),
                contentAlignment = Alignment.Center,
              ) {
                Text(
                  text = emoji,
                  fontSize = 23.sp,
                )
              }
            }

            Spacer(Modifier.width(4.dp))

            // Right-side '+' button (before expansion) -> Pencil button (after expansion)
            Box(
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(34.dp)
                .onGloballyPositioned { coords ->
                  if (coords.isAttached) {
                    actionButtonBoundsInRoot = coords.boundsInRoot()
                  }
                }
                .clip(CircleShape)
                .background(
                  if (isEditingFavorites) MioColors.RoseAccent.copy(alpha = 0.28f)
                  else MioColors.ReactionPillButtonFill
                )
                .border(
                  width = if (isEditingFavorites) 1.5.dp else 1.dp,
                  color = if (isEditingFavorites) MioColors.RoseAccent else MioColors.ContextMenuRimMid,
                  shape = CircleShape,
                )
                .clickable(role = Role.Button) {
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  if (!isExpanded) {
                    isExpanded = true
                  } else {
                    isEditingFavorites = !isEditingFavorites
                    selectedEditSlotIndex = null
                  }
                }
                .testTag("reaction_pill_action_button"),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = if (isExpanded) Icons.Outlined.Edit else Icons.Outlined.Add,
                contentDescription = when {
                  !isExpanded -> MioCopy.REACTION_ADD_DESC
                  isEditingFavorites -> MioCopy.REACTION_EDIT_DONE_DESC
                  else -> MioCopy.REACTION_EDIT_FAVORITES_DESC
                },
                tint = if (isEditingFavorites) MioColors.RoseAccent else MioColors.ContextMenuTextPrimary,
                modifier = Modifier.size(18.dp),
              )
            }
          }
        }
      }
    }

    // 2. Expanded Floating Liquid Glass System Emoji Tray (anchored to '+' / Pencil trigger icon, no bounce/slide)
    Box(
      modifier = Modifier
        .offset { IntOffset(trayX.roundToInt(), trayY.roundToInt()) },
    ) {
      AnimatedVisibility(
        visible = visibleState.targetState && isExpanded,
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
          transformOrigin = trayTransformOrigin,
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
          transformOrigin = trayTransformOrigin,
        ),
      ) {
        Box(
          modifier = Modifier
            .widthIn(max = MioLiquidPhysics.reactionTrayWidthDp.dp)
            .fillMaxWidth()
            .height(MioLiquidPhysics.reactionTrayHeightDp.dp)
            .onSizeChanged { traySize = it }
            .shadow(
              elevation = 22.dp,
              shape = trayShape,
              ambientColor = Color.Black.copy(alpha = 0.78f),
              spotColor = Color.Black.copy(alpha = 0.62f),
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
            .testTag("expanded_emoji_tray"),
        ) {
          LiquidGlassReactionBackdrop(
            sizePx = traySize,
            xPx = trayX,
            yPx = trayY,
            cornerRadiusDp = MioRadii.contextMenu,
            rootOriginInRoot = rootOriginInRoot,
            backdropLayer = backdropLayer,
            backdropOriginInRoot = backdropOriginInRoot,
            glassTop = MioColors.ContextMenuSecondaryGlassTop,
            glassBottom = MioColors.ContextMenuSecondaryGlassBottom,
            modifier = Modifier.matchParentSize(),
          )

          Column(modifier = Modifier.fillMaxSize()) {
            // Top "..." hold-and-swipe drag handle
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .height(MioLiquidPhysics.contextMenuDragHandleHeightDp.dp)
                .semantics {
                  contentDescription = MioCopy.CONTEXT_MENU_DRAG_HANDLE_DESC
                }
                .pointerInput(activeMsg.id, minX, maxTrayX, minY, maxPillY, basePillX, basePillY) {
                  detectDragGestures(
                    onDragStart = {
                      isDraggingHandle = true
                      haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    },
                    onDragEnd = { isDraggingHandle = false },
                    onDragCancel = { isDraggingHandle = false },
                    onDrag = { change, dragAmount ->
                      change.consume()
                      val nextX = (dragOffset.x + dragAmount.x).coerceIn(minX - basePillX, maxPillX - basePillX)
                      val nextY = (dragOffset.y + dragAmount.y).coerceIn(minY - basePillY, maxPillY - basePillY)
                      dragOffset = Offset(nextX, nextY)
                    },
                  )
                }
                .testTag("emoji_tray_drag_handle"),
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

            // Search bar ("Search emoji..." + magnifying glass icon matching Image 2)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = MioSpacing.sm)
                .heightIn(min = 42.dp)
                .clip(RoundedCornerShape(MioRadii.pill))
                .background(MioColors.ReactionSearchFieldFill)
                .border(0.75.dp, MioColors.ContextMenuInnerDivider, RoundedCornerShape(MioRadii.pill))
                .padding(start = MioSpacing.md, end = MioSpacing.xs),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
              ) {
                if (searchQuery.isEmpty()) {
                  Text(
                    text = MioCopy.REACTION_SEARCH_HINT,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 16.sp),
                    color = MioColors.MutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                BasicTextField(
                  value = searchQuery,
                  onValueChange = { searchQuery = it },
                  singleLine = true,
                  textStyle = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 16.sp,
                    color = MioColors.ContextMenuTextPrimary,
                  ),
                  cursorBrush = SolidColor(MioColors.RoseAccent),
                  modifier = Modifier
                    .fillMaxWidth()
                    .testTag("emoji_search_input"),
                )
              }

              if (searchQuery.isNotEmpty()) {
                IconButton(
                  onClick = { searchQuery = "" },
                  modifier = Modifier.size(48.dp),
                ) {
                  Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = MioCopy.SELECTION_CANCEL,
                    tint = MioColors.ContextMenuTextPrimary,
                    modifier = Modifier.size(18.dp),
                  )
                }
              } else {
                Box(
                  modifier = Modifier.size(36.dp),
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = MioCopy.REACTION_SEARCH_HINT,
                    tint = MioColors.ContextMenuTextPrimary,
                    modifier = Modifier.size(22.dp),
                  )
                }
              }
            }

            if (isEditingFavorites) {
              Text(
                text = if (selectedEditSlotIndex != null) {
                  MioCopy.REACTION_EDIT_PICK_EMOJI_HINT
                } else {
                  MioCopy.REACTION_EDIT_PICK_SLOT_HINT
                },
                style = MaterialTheme.typography.labelSmall.copy(
                  fontWeight = FontWeight.Medium,
                  fontSize = 11.5.sp,
                ),
                color = MioColors.RoseAccent,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = MioSpacing.sm, vertical = 6.dp)
                  .testTag("emoji_edit_hint_text"),
              )
            } else {
              Spacer(Modifier.height(6.dp))
            }

            // System Emoji Grid (6 columns matching Image 2)
            if (filteredEmojis.isEmpty()) {
              Box(
                modifier = Modifier
                  .weight(1f)
                  .fillMaxWidth(),
                contentAlignment = Alignment.Center,
              ) {
                Text(
                  text = MioCopy.REACTION_EMPTY_SEARCH,
                  style = MaterialTheme.typography.bodyMedium,
                  color = MioColors.MutedText,
                )
              }
            } else {
              LazyVerticalGrid(
                columns = GridCells.Fixed(MioLiquidPhysics.reactionTrayGridColumns),
                state = gridState,
                contentPadding = PaddingValues(horizontal = MioSpacing.xs, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier
                  .weight(1f)
                  .fillMaxWidth()
                  .testTag("emoji_picker_grid"),
              ) {
                items(
                  items = filteredEmojis,
                  key = { "${it.category.name}_${it.emoji}" },
                ) { item ->
                  Box(
                    modifier = Modifier
                      .heightIn(min = 44.dp)
                      .clip(RoundedCornerShape(10.dp))
                      .clickable(role = Role.Button) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (isEditingFavorites) {
                          val slot = selectedEditSlotIndex
                          if (slot != null && slot in normalizedFavorites.indices) {
                            val updated = normalizedFavorites.toMutableList().apply {
                              set(slot, item.emoji)
                            }
                            onUpdateFavoriteEmojis(updated)
                            selectedEditSlotIndex = null
                          }
                        } else {
                          onSelectEmoji(activeMsg, item.emoji)
                          onDismiss()
                        }
                      }
                      .testTag("emoji_grid_item_${item.emoji}"),
                    contentAlignment = Alignment.Center,
                  ) {
                    Text(
                      text = item.emoji,
                      fontSize = 26.sp,
                    )
                  }
                }
              }
            }

            HorizontalDivider(
              thickness = 0.5.dp,
              color = MioColors.ContextMenuInnerDivider,
            )

            // Bottom Category Icons Bar (matching Image 2 for instant reachability)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(horizontal = MioSpacing.xs)
                .testTag("emoji_category_bar"),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
              EmojiCategory.entries.forEach { category ->
                val isActive = searchQuery.isBlank() && selectedCategory == category
                IconButton(
                  onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    selectedCategory = category
                    if (searchQuery.isNotEmpty()) {
                      searchQuery = ""
                    }
                    scope.launch {
                      gridState.animateScrollToItem(EmojiCatalog.startIndexFor(category))
                    }
                  },
                  modifier = Modifier
                    .weight(1f)
                    .testTag("emoji_category_${category.name}"),
                ) {
                  Icon(
                    imageVector = iconForCategory(category),
                    contentDescription = category.label,
                    tint = if (isActive) MioColors.ContextMenuTextPrimary else MioColors.ReactionCategoryInactive,
                    modifier = Modifier.size(22.dp),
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

private fun iconForCategory(category: EmojiCategory): ImageVector = when (category) {
  EmojiCategory.SMILEYS -> Icons.Outlined.SentimentSatisfied
  EmojiCategory.ANIMALS -> Icons.Outlined.Pets
  EmojiCategory.FOOD -> Icons.Outlined.Fastfood
  EmojiCategory.ACTIVITIES -> Icons.Outlined.SportsSoccer
  EmojiCategory.TRAVEL -> Icons.Outlined.Flight
  EmojiCategory.OBJECTS -> Icons.Outlined.Lightbulb
}

@Composable
private fun LiquidGlassReactionBackdrop(
  sizePx: IntSize,
  xPx: Float,
  yPx: Float,
  cornerRadiusDp: Dp?,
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
      sizePx.width > 0 &&
      sizePx.height > 0
    ) {
      val offsetInBackdropX = (rootOriginInRoot.x - backdropOriginInRoot.x) + xPx
      val offsetInBackdropY = (rootOriginInRoot.y - backdropOriginInRoot.y) + yPx
      Canvas(
        modifier = Modifier
          .matchParentSize()
          .liquidGlassLensShader(
            sizePx = sizePx,
            focalX = 0.5f,
            focalY = 0.5f,
            magnification = MioLiquidPhysics.contextMenuMagnification,
            bezelDp = MioLiquidPhysics.contextMenuBezelDp.dp,
            refractionDp = MioLiquidPhysics.contextMenuRefractionDp.dp,
            dispersionDp = 0.dp,
            tirGlow = 0f,
            saturation = MioLiquidPhysics.contextMenuSaturation,
            verticalRefractScale = 1f,
            cornerRadiusDp = cornerRadiusDp,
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
            colors = listOf(glassTop, glassBottom)
          )
        ),
    )
  }
}
