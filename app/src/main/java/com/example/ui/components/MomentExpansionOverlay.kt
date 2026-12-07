package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.ui.theme.MioColors
import java.io.File
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

@Immutable
data class MomentExpansionSession(
  val card: ImageCardData,
  val sourceBounds: Rect,
  val isPeekMode: Boolean,
)

class MomentOverlayController {
  var session by mutableStateOf<MomentExpansionSession?>(null)
    private set

  var isPinching by mutableStateOf(false)
    private set

  var livePeekZoom by mutableFloatStateOf(1f)
    private set

  var livePeekPan by mutableStateOf(Offset.Zero)
    private set

  val hiddenCardId: Int?
    get() = session?.card?.id

  fun openExpanded(card: ImageCardData, sourceBounds: Rect) {
    isPinching = false
    livePeekZoom = 1f
    livePeekPan = Offset.Zero
    session =
      MomentExpansionSession(
        card = card,
        sourceBounds = sourceBounds,
        isPeekMode = false,
      )
  }

  fun startPeek(card: ImageCardData, sourceBounds: Rect) {
    isPinching = true
    livePeekZoom = 1f
    livePeekPan = Offset.Zero
    session =
      MomentExpansionSession(
        card = card,
        sourceBounds = sourceBounds,
        isPeekMode = true,
      )
  }

  fun updatePeekTransform(zoomChange: Float, panChange: Offset) {
    if (!isPinching) return
    livePeekZoom = (livePeekZoom * zoomChange).coerceIn(0.65f, 4.5f)
    livePeekPan = livePeekPan + panChange
  }

  fun endPeek() {
    isPinching = false
  }

  fun clear() {
    session = null
    isPinching = false
    livePeekZoom = 1f
    livePeekPan = Offset.Zero
  }
}

val LocalMomentOverlayController = compositionLocalOf<MomentOverlayController?> { null }

private const val ExpandDurationMs = 240
private const val CompactDurationMs = 220
private val SmoothEaseOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

@Composable
fun MomentExpansionOverlay(
  controller: MomentOverlayController,
  modifier: Modifier = Modifier,
) {
  val currentSession = controller.session ?: return
  val density = LocalDensity.current
  val scope = rememberCoroutineScope()
  val card = currentSession.card

  var overlayRootOffset by remember { mutableStateOf(Offset.Zero) }
  var isClosing by remember(currentSession) { mutableStateOf(false) }

  val expandProgress = remember(currentSession) { Animatable(0f) }
  val zoomAnim = remember(currentSession) { Animatable(1f) }
  val panAnim = remember(currentSession) { Animatable(Offset.Zero, Offset.VectorConverter) }
  val dragOffsetY = remember(currentSession) { Animatable(0f) }

  var isLiked by remember(card.id) { mutableStateOf(false) }
  var showFullCaption by remember(card.id) { mutableStateOf(false) }
  val captionWords = remember(card.caption) { card.caption.split("\\s+".toRegex()) }
  val truncatedCaption = remember(captionWords) {
    if (captionWords.size > 5) {
      captionWords.take(5).joinToString(" ") + "..."
    } else {
      card.caption
    }
  }

  fun triggerCompact() {
    if (isClosing) return
    isClosing = true
    scope.launch {
      coroutineScope {
        launch {
          expandProgress.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = CompactDurationMs, easing = SmoothEaseOut),
          )
        }
        launch {
          zoomAnim.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = CompactDurationMs, easing = SmoothEaseOut),
          )
        }
        launch {
          panAnim.animateTo(
            targetValue = Offset.Zero,
            animationSpec = tween(durationMillis = CompactDurationMs, easing = SmoothEaseOut),
          )
        }
        launch {
          dragOffsetY.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = CompactDurationMs, easing = SmoothEaseOut),
          )
        }
      }
      controller.clear()
    }
  }

  LaunchedEffect(currentSession) {
    if (!currentSession.isPeekMode || controller.isPinching) {
      expandProgress.animateTo(
        targetValue = 1f,
        animationSpec = tween(durationMillis = ExpandDurationMs, easing = SmoothEaseOut),
      )
    }
  }

  LaunchedEffect(currentSession, controller.isPinching, controller.livePeekZoom, controller.livePeekPan) {
    if (!currentSession.isPeekMode) return@LaunchedEffect
    if (controller.isPinching) {
      zoomAnim.snapTo(controller.livePeekZoom)
      panAnim.snapTo(controller.livePeekPan)
    }
  }

  LaunchedEffect(currentSession, controller.isPinching) {
    if (currentSession.isPeekMode && !controller.isPinching) {
      triggerCompact()
    }
  }

  BackHandler(enabled = !currentSession.isPeekMode && !isClosing) {
    triggerCompact()
  }

  val imageBitmap = remember(card.imagePath) {
    if (!card.imagePath.isNullOrBlank()) {
      runCatching {
        val file = File(card.imagePath)
        if (file.exists()) {
          BitmapFactory.decodeFile(file.absolutePath)
        } else null
      }.getOrNull()
    } else null
  }
  val fallbackPainter =
    if (imageBitmap == null && card.imageRes != 0) {
      painterResource(id = card.imageRes)
    } else null

  val dismissThresholdPx = with(density) { 72.dp.toPx() }
  val dismissVelocityPx = with(density) { 650.dp.toPx() }

  BoxWithConstraints(
    modifier =
      modifier
        .fillMaxSize()
        .onGloballyPositioned { coords -> overlayRootOffset = coords.positionInRoot() }
        .then(
          if (!currentSession.isPeekMode) {
            Modifier.pointerInput(currentSession) {
              awaitEachGesture {
                val firstDown = awaitFirstDown(requireUnconsumed = true)
                val velocityTracker = VelocityTracker()
                velocityTracker.addPosition(firstDown.uptimeMillis, firstDown.position)

                scope.launch {
                  zoomAnim.stop()
                  panAnim.stop()
                  dragOffsetY.stop()
                }

                var wasPinching = false
                var isVerticalDragging = false
                var anyConsumedByChild = false
                var totalDx = 0f
                var totalDy = 0f

                while (true) {
                  val event = awaitPointerEvent()
                  val pressed = event.changes.filter { it.pressed }
                  if (pressed.isEmpty()) {
                    if (event.changes.any { it.isConsumed }) {
                      anyConsumedByChild = true
                    }
                    break
                  }

                  if (pressed.size >= 2) {
                    wasPinching = true
                    isVerticalDragging = false
                    val zoomChange = event.calculateZoom()
                    val panChange = event.calculatePan()
                    val nextZoom = (zoomAnim.value * zoomChange).coerceIn(0.65f, 5f)
                    val nextPan = panAnim.value + panChange
                    scope.launch {
                      zoomAnim.snapTo(nextZoom)
                      panAnim.snapTo(nextPan)
                    }
                    pressed.forEach { it.consume() }
                  } else if (wasPinching) {
                    val panChange = event.calculatePan()
                    if (panChange != Offset.Zero) {
                      val nextPan = panAnim.value + panChange
                      scope.launch { panAnim.snapTo(nextPan) }
                    }
                    pressed.forEach { it.consume() }
                  } else {
                    val change = pressed.first()
                    val delta = change.position - change.previousPosition
                    totalDx += delta.x
                    totalDy += delta.y
                    velocityTracker.addPosition(change.uptimeMillis, change.position)

                    if (!isVerticalDragging &&
                      abs(totalDy) > viewConfiguration.touchSlop &&
                      abs(totalDy) > abs(totalDx) * 0.8f
                    ) {
                      isVerticalDragging = true
                    }

                    if (isVerticalDragging) {
                      change.consume()
                      val nextDragY = dragOffsetY.value + delta.y
                      scope.launch { dragOffsetY.snapTo(nextDragY) }
                    }
                  }
                }

                if (wasPinching) {
                  // Stay expanded after pinch release; smoothly restore default expanded form
                  scope.launch {
                    coroutineScope {
                      launch {
                        zoomAnim.animateTo(
                          targetValue = 1f,
                          animationSpec = spring(stiffness = 480f, dampingRatio = 0.84f),
                        )
                      }
                      launch {
                        panAnim.animateTo(
                          targetValue = Offset.Zero,
                          animationSpec = spring(stiffness = 480f, dampingRatio = 0.84f),
                        )
                      }
                      launch {
                        dragOffsetY.animateTo(
                          targetValue = 0f,
                          animationSpec = spring(stiffness = 480f, dampingRatio = 0.84f),
                        )
                      }
                    }
                  }
                } else if (isVerticalDragging) {
                  val velocityY = velocityTracker.calculateVelocity().y
                  if (abs(dragOffsetY.value) > dismissThresholdPx || abs(velocityY) > dismissVelocityPx) {
                    triggerCompact()
                  } else {
                    scope.launch {
                      dragOffsetY.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(stiffness = 500f, dampingRatio = 0.85f),
                      )
                    }
                  }
                } else if (
                  !anyConsumedByChild &&
                  abs(totalDx) <= viewConfiguration.touchSlop &&
                  abs(totalDy) <= viewConfiguration.touchSlop &&
                  !isClosing
                ) {
                  triggerCompact()
                }
              }
            }
          } else {
            Modifier
          }
        )
        .testTag("moment_expansion_overlay"),
  ) {
    val containerWidthPx = with(density) { maxWidth.toPx() }
    val containerHeightPx = with(density) { maxHeight.toPx() }

    val localSourceBounds = remember(currentSession.sourceBounds, overlayRootOffset) {
      Rect(
        left = currentSession.sourceBounds.left - overlayRootOffset.x,
        top = currentSession.sourceBounds.top - overlayRootOffset.y,
        right = currentSession.sourceBounds.right - overlayRootOffset.x,
        bottom = currentSession.sourceBounds.bottom - overlayRootOffset.y,
      )
    }

    val intrinsicWidth =
      imageBitmap?.width?.toFloat()
        ?: fallbackPainter?.intrinsicSize?.width?.takeIf { it.isFinite() && it > 0f }
        ?: (localSourceBounds.width - with(density) { 28.dp.toPx() }).coerceAtLeast(1f)
    val intrinsicHeight =
      imageBitmap?.height?.toFloat()
        ?: fallbackPainter?.intrinsicSize?.height?.takeIf { it.isFinite() && it > 0f }
        ?: (localSourceBounds.height - with(density) { 144.dp.toPx() }).coerceAtLeast(1f)

    // Chrome inside card: 14dp*2 padding + 36dp header + 36dp actions + ~20dp caption + 24dp spacings = 144dp
    val horizontalPaddingPx = with(density) { 28.dp.toPx() }
    val chromeHeightPx = with(density) { 144.dp.toPx() }
    val maxTargetWidth = min(containerWidthPx - with(density) { 20.dp.toPx() }, with(density) { 440.dp.toPx() })
    val maxTargetHeight = (containerHeightPx - with(density) { 112.dp.toPx() }).coerceAtLeast(localSourceBounds.height)
    val maxInnerWidth = (maxTargetWidth - horizontalPaddingPx).coerceAtLeast(1f)
    val maxInnerHeight = (maxTargetHeight - chromeHeightPx).coerceAtLeast(1f)

    val fitScale = min(maxInnerWidth / intrinsicWidth, maxInnerHeight / intrinsicHeight)
    val idealInnerWidth = intrinsicWidth * fitScale
    val minTargetWidth = min(localSourceBounds.width, maxTargetWidth)
    val targetWidth = (idealInnerWidth + horizontalPaddingPx).coerceIn(minTargetWidth, maxTargetWidth)
    val targetInnerWidth = (targetWidth - horizontalPaddingPx).coerceAtLeast(1f)
    val aspectMatchedInnerHeight = targetInnerWidth * (intrinsicHeight / intrinsicWidth)
    val targetHeight = (aspectMatchedInnerHeight + chromeHeightPx)
      .coerceIn(min(localSourceBounds.height, maxTargetHeight), maxTargetHeight)

    val targetLeft = (containerWidthPx - targetWidth) / 2f
    val targetTop = (containerHeightPx - targetHeight) / 2f
    val targetRect = Rect(targetLeft, targetTop, targetLeft + targetWidth, targetTop + targetHeight)

    val progress = expandProgress.value.coerceIn(0f, 1f)
    val currentRect = lerpRect(localSourceBounds, targetRect, progress)
    val currentCornerRadius = lerp(32.dp, 28.dp, progress)

    val dragFraction =
      if (containerHeightPx > 0f) (abs(dragOffsetY.value) / (containerHeightPx * 0.5f)).coerceIn(0f, 1f)
      else 0f
    val dragScale = 1f - (dragFraction * 0.14f)
    val backdropAlpha = progress * 0.88f * (1f - dragFraction * 0.6f)

    // Dimming backdrop
    Box(
      modifier =
        Modifier
          .fillMaxSize()
          .background(MioColors.PureBlack.copy(alpha = backdropAlpha)),
    )

    // Expanded full card frame with identical frosted glass styling
    val boxWidthDp = with(density) { currentRect.width.toDp() }
    val boxHeightDp = with(density) { currentRect.height.toDp() }
    val shape = RoundedCornerShape(currentCornerRadius)

    Box(
      modifier =
        Modifier
          .offset {
            IntOffset(
              x = currentRect.left.roundToInt(),
              y = currentRect.top.roundToInt(),
            )
          }
          .size(width = boxWidthDp, height = boxHeightDp)
          .graphicsLayer {
            val combinedScale = zoomAnim.value * dragScale
            scaleX = combinedScale
            scaleY = combinedScale
            translationX = panAnim.value.x
            translationY = panAnim.value.y + dragOffsetY.value
          },
    ) {
      FrostedMomentCardContainer(
        card = card,
        shape = shape,
        modifier = Modifier.fillMaxSize(),
      ) {
        Column(
          modifier =
            Modifier
              .fillMaxSize()
              .padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          // Card Top Bar (Avatar, Username, Verified, Hamburger)
          Row(
            modifier = Modifier.fillMaxWidth().height(36.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              val avatarBitmap = remember(card.avatarPath) {
                if (!card.avatarPath.isNullOrBlank()) {
                  runCatching {
                    val file = File(card.avatarPath)
                    if (file.exists()) {
                      val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                      BitmapFactory.decodeFile(file.absolutePath, opts)
                    } else null
                  }.getOrNull()
                } else null
              }
              if (avatarBitmap != null) {
                Image(
                  bitmap = avatarBitmap.asImageBitmap(),
                  contentDescription = null,
                  contentScale = ContentScale.Crop,
                  modifier = Modifier.size(32.dp).clip(CircleShape),
                )
              } else if (!card.avatarUrl.isNullOrBlank()) {
                AsyncImage(
                  model = card.avatarUrl,
                  contentDescription = null,
                  contentScale = ContentScale.Crop,
                  modifier = Modifier.size(32.dp).clip(CircleShape),
                )
              } else {
                Box(
                  modifier =
                    Modifier
                      .size(32.dp)
                      .clip(CircleShape)
                      .background(Color.White.copy(alpha = 0.12f)),
                  contentAlignment = Alignment.Center,
                ) {
                  Image(
                    painter = painterResource(id = card.avatarRes.takeIf { it != 0 } ?: R.drawable.ic_default_profile),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(18.dp),
                  )
                }
              }
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Text(
                  text = card.username,
                  color = MaterialTheme.colorScheme.onSurface,
                  fontSize = 14.sp,
                  fontWeight = FontWeight.Bold,
                  maxLines = 1,
                )
                Icon(
                  imageVector = Icons.Rounded.CheckCircle,
                  contentDescription = "Verified",
                  tint = Color(0xFF3897F0),
                  modifier = Modifier.size(14.dp),
                )
              }
            }

            IconButton(
              onClick = { showFullCaption = !showFullCaption },
              modifier = Modifier.size(32.dp),
            ) {
              Icon(
                imageVector = Icons.Outlined.Menu,
                contentDescription = "Toggle Caption",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
              )
            }
          }

          // Expanded Image Container
          Box(
            modifier =
              Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(CarouselInnerImageCornerRadiusDp))
                .background(Color.Black.copy(alpha = 0.35f)),
          ) {
            val imageScale = if (progress > 0.98f) ContentScale.Fit else ContentScale.Crop
            if (imageBitmap != null) {
              Image(
                bitmap = imageBitmap.asImageBitmap(),
                contentDescription = card.contentDescription,
                contentScale = imageScale,
                modifier = Modifier.fillMaxSize(),
              )
            } else if (!card.imageUrl.isNullOrBlank()) {
              AsyncImage(
                model = card.imageUrl,
                contentDescription = card.contentDescription,
                contentScale = imageScale,
                modifier = Modifier.fillMaxSize(),
              )
            } else if (fallbackPainter != null) {
              Image(
                painter = fallbackPainter,
                contentDescription = card.contentDescription,
                contentScale = imageScale,
                modifier = Modifier.fillMaxSize(),
              )
            }
          }

          // Action Buttons Row (Like, Comment, Share, Hamburger)
          Row(
            modifier = Modifier.fillMaxWidth().height(36.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
              IconButton(
                onClick = { isLiked = !isLiked },
                modifier = Modifier.size(32.dp),
              ) {
                Icon(
                  imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                  contentDescription = "Like",
                  tint = if (isLiked) Color(0xFFED4956) else MaterialTheme.colorScheme.onSurface,
                  modifier = Modifier.size(24.dp),
                )
              }

              IconButton(
                onClick = {},
                modifier = Modifier.size(32.dp),
              ) {
                Icon(
                  imageVector = Icons.Outlined.ChatBubbleOutline,
                  contentDescription = "Comment",
                  tint = MaterialTheme.colorScheme.onSurface,
                  modifier = Modifier.size(22.dp),
                )
              }

              IconButton(
                onClick = {},
                modifier = Modifier.size(32.dp),
              ) {
                Icon(
                  imageVector = Icons.Outlined.Send,
                  contentDescription = "Share",
                  tint = MaterialTheme.colorScheme.onSurface,
                  modifier = Modifier.size(22.dp),
                )
              }
            }

            IconButton(
              onClick = { showFullCaption = !showFullCaption },
              modifier = Modifier.size(32.dp),
            ) {
              Icon(
                imageVector = Icons.Outlined.Menu,
                contentDescription = "Toggle Caption",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp),
              )
            }
          }

          // Caption
          Text(
            text =
              buildAnnotatedString {
                withStyle(style = SpanStyle(fontWeight = FontWeight.Bold)) {
                  append(card.username)
                }
                append(" ")
                append(if (showFullCaption) card.caption else truncatedCaption)
              },
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 13.sp,
            maxLines = if (showFullCaption) Int.MAX_VALUE else 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
          )
        }
      }
    }

    // Close button when expanded via tap
    if (!currentSession.isPeekMode) {
      val closeAlpha = (progress * (1f - dragFraction * 1.4f)).coerceIn(0f, 1f)
      if (closeAlpha > 0.05f) {
        IconButton(
          onClick = { triggerCompact() },
          modifier =
            Modifier
              .align(Alignment.TopEnd)
              .statusBarsPadding()
              .padding(16.dp)
              .size(44.dp)
              .graphicsLayer { alpha = closeAlpha }
              .background(MioColors.PureBlack.copy(alpha = 0.55f), CircleShape)
              .testTag("moment_expansion_close_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = "Close",
            tint = MioColors.PrimaryText,
          )
        }
      }
    }
  }
}

private fun lerpRect(start: Rect, stop: Rect, fraction: Float): Rect {
  return Rect(
    left = start.left + (stop.left - start.left) * fraction,
    top = start.top + (stop.top - start.top) * fraction,
    right = start.right + (stop.right - start.right) * fraction,
    bottom = start.bottom + (stop.bottom - start.bottom) * fraction,
  )
}
