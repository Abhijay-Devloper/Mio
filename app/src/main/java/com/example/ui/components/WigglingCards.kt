package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.example.R
import com.example.ui.theme.MioColors
import com.example.ui.theme.MioTheme
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.launch

@Immutable
data class ImageCardData(
  val id: Int,
  @DrawableRes val imageRes: Int = 0,
  @DrawableRes val avatarRes: Int = 0,
  val imagePath: String? = null,
  val avatarPath: String? = null,
  val imageUrl: String? = null,
  val avatarUrl: String? = null,
  val username: String,
  val caption: String,
  val contentDescription: String,
)

private val DragBufferDp = 60.dp
private val VelocityThresholdDp = 500.dp
private val CardHeightDp = 400.dp
private val CardGapDp = 40.dp
private val CardCornerRadiusDp = 32.dp
val CarouselInnerImageCornerRadiusDp = 16.dp
private val CardPaddingDp = 14.dp

@Composable
fun WigglingCards(
  cards: List<ImageCardData>,
  modifier: Modifier = Modifier,
  initialIndex: Int = 1,
  hiddenCardId: Int? = null,
  onCardClick: ((ImageCardData, Rect) -> Unit)? = null,
  onPinchStart: ((ImageCardData, Rect) -> Unit)? = null,
  onPinchTransform: ((Float, Offset) -> Unit)? = null,
  onPinchEnd: (() -> Unit)? = null,
  onLikeClick: ((ImageCardData) -> Unit)? = null,
  onCommentClick: ((ImageCardData) -> Unit)? = null,
  onShareClick: ((ImageCardData) -> Unit)? = null,
  onBookmarkClick: ((ImageCardData) -> Unit)? = null,
  onMoreClick: ((ImageCardData) -> Unit)? = null,
) {
  if (cards.isEmpty()) return

  val density = LocalDensity.current
  val coroutineScope = rememberCoroutineScope()
  var activeIndex by
    remember(cards.size) { mutableIntStateOf(initialIndex.coerceIn(0, cards.lastIndex)) }

  BoxWithConstraints(
    modifier = modifier.fillMaxWidth().padding(vertical = 24.dp),
    contentAlignment = Alignment.Center,
  ) {
    val cardWidth: Dp = remember(maxWidth) { min(maxWidth - 48.dp, 320.dp).coerceAtLeast(240.dp) }
    val cardWidthPx = with(density) { cardWidth.toPx() }
    val gapPx = with(density) { CardGapDp.toPx() }
    val stepPx = cardWidthPx + gapPx
    val dragBufferPx = with(density) { DragBufferDp.toPx() }
    val velocityThresholdPx = with(density) { VelocityThresholdDp.toPx() }

    val currentStepPx by rememberUpdatedState(stepPx)
    val currentLastIndex by rememberUpdatedState(cards.lastIndex)

    val offsetX = remember { Animatable(-(activeIndex * stepPx)) }
    val springSpec = remember { spring<Float>(stiffness = 320f, dampingRatio = 0.85f) }

    LaunchedEffect(activeIndex, stepPx) {
      val target = -(activeIndex * stepPx)
      offsetX.animateTo(targetValue = target, animationSpec = springSpec)
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Box(
        modifier =
          Modifier.fillMaxWidth()
            .padding(top = 8.dp)
            .height(CardHeightDp)
            .pointerInput(cards.size, stepPx) {
              val velocityTracker = VelocityTracker()
              var dragDeltaTotal = 0f

              detectHorizontalDragGestures(
                onDragStart = {
                  dragDeltaTotal = 0f
                  velocityTracker.resetTracking()
                  coroutineScope.launch { offsetX.stop() }
                },
                onHorizontalDrag = { change, dragAmount ->
                  change.consume()
                  velocityTracker.addPosition(change.uptimeMillis, change.position)
                  dragDeltaTotal += dragAmount
                  val minOffset = -(currentLastIndex * currentStepPx)
                  coroutineScope.launch {
                    offsetX.snapTo((offsetX.value + dragAmount).coerceIn(minOffset, 0f))
                  }
                },
                onDragEnd = {
                  val velocityX = velocityTracker.calculateVelocity().x
                  val nextIndex =
                    when {
                      dragDeltaTotal < -dragBufferPx || velocityX < -velocityThresholdPx ->
                        (activeIndex + 1).coerceAtMost(currentLastIndex)
                      dragDeltaTotal > dragBufferPx || velocityX > velocityThresholdPx ->
                        (activeIndex - 1).coerceAtLeast(0)
                      else -> activeIndex
                    }
                  if (nextIndex != activeIndex) {
                    activeIndex = nextIndex
                  } else {
                    coroutineScope.launch {
                      offsetX.animateTo(-(activeIndex * currentStepPx), springSpec)
                    }
                  }
                },
                onDragCancel = {
                  coroutineScope.launch {
                    offsetX.animateTo(-(activeIndex * currentStepPx), springSpec)
                  }
                },
              )
            },
        contentAlignment = Alignment.Center,
      ) {
        cards.forEachIndexed { index, card ->
          val center = -(index * stepPx)
          val distance = offsetX.value - center
          val zOrder = 1f - (abs(distance) / stepPx).coerceIn(0f, 1f)

          WigglingImageCardItem(
            card = card,
            cardWidth = cardWidth,
            translationX = (index * stepPx) + offsetX.value,
            distance = distance,
            cardWidthPx = cardWidthPx,
            cameraDistancePx = 12f * density.density,
            isImageHidden = hiddenCardId == card.id,
            onCardClick =
              onCardClick?.let { callback ->
                { bounds ->
                  if (index != activeIndex) {
                    activeIndex = index
                  }
                  callback(card, bounds)
                }
              },
            onPinchStart =
              onPinchStart?.let { callback ->
                { bounds ->
                  if (index != activeIndex) {
                    activeIndex = index
                  }
                  callback(card, bounds)
                }
              },
            onPinchTransform = onPinchTransform,
            onPinchEnd = onPinchEnd,
            onLikeClick = { onLikeClick?.invoke(card) },
            onCommentClick = { onCommentClick?.invoke(card) },
            onShareClick = { onShareClick?.invoke(card) },
            onBookmarkClick = { onBookmarkClick?.invoke(card) },
            onMoreClick = { onMoreClick?.invoke(card) },
            modifier = Modifier.zIndex(zOrder),
          )
        }
      }

      Spacer(modifier = Modifier.height(24.dp))

      Row(
        horizontalArrangement = Arrangement.spacedBy(0.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        cards.forEachIndexed { index, _ ->
          val isSelected = index == activeIndex
          val dotInteraction = remember { MutableInteractionSource() }
          val isDotPressed by dotInteraction.collectIsPressedAsState()
          val dotScale by
            animateFloatAsState(
              targetValue = if (isDotPressed) 0.85f else 1f,
              animationSpec = spring(stiffness = 500f, dampingRatio = 0.8f),
              label = "dot_scale",
            )
          val dotColor by
            animateColorAsState(
              targetValue =
                if (isSelected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceContainerHighest,
              animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
              label = "dot_color",
            )
          val dotDescription = stringResource(R.string.cd_select_card_page, index + 1, cards.size)

          Box(
            modifier =
              Modifier.size(width = 24.dp, height = 48.dp)
                .clip(CircleShape)
                .clickable(
                  interactionSource = dotInteraction,
                  indication = ripple(bounded = false, radius = 18.dp),
                  role = Role.Tab,
                  onClick = { activeIndex = index },
                )
                .semantics { contentDescription = dotDescription }
                .testTag("pagination_dot_$index"),
            contentAlignment = Alignment.Center,
          ) {
            Box(
              modifier =
                Modifier.size(12.dp)
                  .graphicsLayer {
                    scaleX = dotScale
                    scaleY = dotScale
                  }
                  .clip(CircleShape)
                  .background(dotColor)
            )
          }
        }
      }
    }
  }
}

@Composable
private fun WigglingImageCardItem(
  card: ImageCardData,
  cardWidth: Dp,
  translationX: Float,
  distance: Float,
  cardWidthPx: Float,
  cameraDistancePx: Float,
  isImageHidden: Boolean,
  onCardClick: ((Rect) -> Unit)?,
  onPinchStart: ((Rect) -> Unit)?,
  onPinchTransform: ((Float, Offset) -> Unit)?,
  onPinchEnd: (() -> Unit)?,
  onLikeClick: () -> Unit,
  onCommentClick: () -> Unit,
  onShareClick: () -> Unit,
  onBookmarkClick: () -> Unit,
  onMoreClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val rotateDeg =
    interpolatePiecewise(
      value = distance,
      inputRange =
        floatArrayOf(-cardWidthPx, -cardWidthPx * 0.1f, 0f, cardWidthPx * 0.1f, cardWidthPx),
      outputRange = floatArrayOf(10f, 10f, 0f, -10f, -10f),
    )
  val blurDp =
    interpolatePiecewise(
        value = distance,
        inputRange =
          floatArrayOf(-cardWidthPx, -cardWidthPx * 0.2f, 0f, cardWidthPx * 0.2f, cardWidthPx),
        outputRange = floatArrayOf(4f, 2f, 0f, 2f, 4f),
      )
      .dp
  val cardAlpha =
    interpolatePiecewise(
      value = distance,
      inputRange =
        floatArrayOf(-cardWidthPx, -cardWidthPx * 0.2f, 0f, cardWidthPx * 0.2f, cardWidthPx),
      outputRange = floatArrayOf(0f, 0.8f, 1f, 0.8f, 0f),
    )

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

  var cardBoundsInRoot by remember { mutableStateOf<Rect?>(null) }
  val currentOnPinchStart by rememberUpdatedState(onPinchStart)
  val currentOnPinchTransform by rememberUpdatedState(onPinchTransform)
  val currentOnPinchEnd by rememberUpdatedState(onPinchEnd)
  val shape = RoundedCornerShape(CardCornerRadiusDp)

  Surface(
    modifier =
      modifier
        .width(cardWidth)
        .height(CardHeightDp)
        .graphicsLayer {
          this.translationX = translationX
          this.rotationZ = rotateDeg
          this.alpha = if (isImageHidden) 0f else cardAlpha
          this.cameraDistance = cameraDistancePx
        }
        .onGloballyPositioned { coordinates -> cardBoundsInRoot = coordinates.boundsInRoot() }
        .then(
          if (blurDp > 0.dp) {
            Modifier.blur(radius = blurDp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
          } else {
            Modifier
          }
        )
        .clip(shape)
        .pointerInput(card.id) {
          awaitPointerEventScope {
            var isPinching = false
            while (true) {
              val event = awaitPointerEvent()
              val pressedChanges = event.changes.filter { it.pressed }
              if (pressedChanges.size >= 2) {
                if (!isPinching) {
                  isPinching = true
                  cardBoundsInRoot?.let { bounds -> currentOnPinchStart?.invoke(bounds) }
                } else {
                  val zoomChange = event.calculateZoom()
                  val panChange = event.calculatePan()
                  if (zoomChange != 1f || panChange != Offset.Zero) {
                    currentOnPinchTransform?.invoke(zoomChange, panChange)
                  }
                }
                pressedChanges.forEach { it.consume() }
              } else if (isPinching && pressedChanges.isNotEmpty()) {
                val panChange = event.calculatePan()
                if (panChange != Offset.Zero) {
                  currentOnPinchTransform?.invoke(1f, panChange)
                }
                pressedChanges.forEach { it.consume() }
              }
              val released = event.changes.all { !it.pressed }
              if (released && isPinching) {
                isPinching = false
                currentOnPinchEnd?.invoke()
              }
            }
          }
        }
        .testTag("wiggling_card_${card.id}"),
    shape = shape,
    color = Color.Transparent,
    border = null,
  ) {
    FrostedMomentCardContainer(
      card = card,
      shape = shape,
      modifier = Modifier.fillMaxSize(),
    ) {
      Column(
        modifier = Modifier.fillMaxSize().padding(CardPaddingDp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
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
                Modifier.size(32.dp)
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
          modifier = Modifier.size(32.dp).testTag("caption_menu_button_${card.id}"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Menu,
            contentDescription = "Toggle Caption",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
          )
        }
      }

      Box(
        modifier =
          Modifier.fillMaxWidth()
            .weight(1f)
            .clip(RoundedCornerShape(CarouselInnerImageCornerRadiusDp))
            .background(Color.Black.copy(alpha = 0.35f))
            .then(
              if (onCardClick != null) {
                Modifier.clickable(
                  role = Role.Image,
                  onClick = { cardBoundsInRoot?.let(onCardClick) },
                )
              } else {
                Modifier
              }
            )
      ) {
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
        if (imageBitmap != null) {
          Image(
            bitmap = imageBitmap.asImageBitmap(),
            contentDescription = card.contentDescription,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        } else if (!card.imageUrl.isNullOrBlank()) {
          AsyncImage(
            model = card.imageUrl,
            contentDescription = card.contentDescription,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        } else if (card.imageRes != 0) {
          Image(
            painter = painterResource(id = card.imageRes),
            contentDescription = card.contentDescription,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        }
      }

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
            onClick = {
              isLiked = !isLiked
              onLikeClick()
            },
            modifier = Modifier.size(32.dp).testTag("like_button_${card.id}"),
          ) {
            Icon(
              imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
              contentDescription = "Like",
              tint = if (isLiked) Color(0xFFED4956) else MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.size(24.dp),
            )
          }

          IconButton(
            onClick = onCommentClick,
            modifier = Modifier.size(32.dp).testTag("comment_button_${card.id}"),
          ) {
            Icon(
              imageVector = Icons.Outlined.ChatBubbleOutline,
              contentDescription = "Comment",
              tint = MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.size(22.dp),
            )
          }

          IconButton(
            onClick = onShareClick,
            modifier = Modifier.size(32.dp).testTag("share_button_${card.id}"),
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
          modifier = Modifier.size(32.dp).testTag("caption_bottom_button_${card.id}"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Menu,
            contentDescription = "Toggle Caption",
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(22.dp),
          )
        }
      }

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
}

@Composable
internal fun FrostedMomentCardContainer(
  card: ImageCardData,
  shape: Shape,
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  val ambientBitmap = remember(card.imagePath) {
    if (!card.imagePath.isNullOrBlank()) {
      runCatching {
        val file = File(card.imagePath)
        if (file.exists()) {
          val opts = BitmapFactory.Options().apply { inSampleSize = 8 }
          BitmapFactory.decodeFile(file.absolutePath, opts)
        } else null
      }.getOrNull()
    } else null
  }

  val liquidRimBrush = remember {
    Brush.linearGradient(
      colors = listOf(
        MioColors.GlassRimBright,
        MioColors.VideoCallIconIce.copy(alpha = 0.28f),
        MioColors.GlassRimSubtle,
        MioColors.GlassRimBright.copy(alpha = 0.45f),
      ),
    )
  }

  Surface(
    modifier = modifier,
    shape = shape,
    color = MioColors.PureBlack.copy(alpha = 0.84f),
    border = BorderStroke(1.dp, liquidRimBrush),
  ) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .drawWithContent {
          drawContent()
          val radiusPx = CardCornerRadiusDp.toPx()
          val corner = CornerRadius(radiusPx, radiusPx)

          // Crisp top meniscus highlight (clear liquid glass bevel, not milky frost)
          drawRoundRect(
            brush = Brush.verticalGradient(
              colors = listOf(
                Color.White.copy(alpha = 0.14f),
                Color.White.copy(alpha = 0.02f),
                Color.Transparent,
              ),
              startY = 0f,
              endY = size.height * 0.16f,
            ),
            cornerRadius = corner,
          )

          // Subtle TIR chromatic edge glints along curved left & right walls
          drawRoundRect(
            brush = Brush.horizontalGradient(
              0.0f to MioColors.GlassTirCyan.copy(alpha = 0.12f),
              0.04f to Color.Transparent,
              0.96f to Color.Transparent,
              1.0f to MioColors.GlassTirWarm.copy(alpha = 0.12f),
            ),
            cornerRadius = corner,
          )

          // Inner glass thickness lip
          val inset = 1.2.dp.toPx()
          drawRoundRect(
            color = MioColors.GlassInnerShadow,
            topLeft = Offset(inset, inset),
            size = Size(
              (size.width - inset * 2f).coerceAtLeast(0f),
              (size.height - inset * 2f).coerceAtLeast(0f),
            ),
            cornerRadius = CornerRadius(
              (radiusPx - inset).coerceAtLeast(0f),
              (radiusPx - inset).coerceAtLeast(0f),
            ),
            style = Stroke(width = 0.9.dp.toPx()),
          )
        },
    ) {
      // Subtle low-blur ambient color reflection from the moment photo (never murky grey frost)
      if (ambientBitmap != null) {
        Image(
          bitmap = ambientBitmap.asImageBitmap(),
          contentDescription = null,
          contentScale = ContentScale.Crop,
          modifier =
            Modifier
              .fillMaxSize()
              .graphicsLayer {
                scaleX = 1.18f
                scaleY = 1.18f
                alpha = 0.22f
              }
              .blur(radius = 12.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle),
        )
      } else if (!card.imageUrl.isNullOrBlank()) {
        AsyncImage(
          model = card.imageUrl,
          contentDescription = null,
          contentScale = ContentScale.Crop,
          modifier =
            Modifier
              .fillMaxSize()
              .graphicsLayer {
                scaleX = 1.18f
                scaleY = 1.18f
                alpha = 0.22f
              }
              .blur(radius = 12.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle),
        )
      } else if (card.imageRes != 0) {
        Image(
          painter = painterResource(id = card.imageRes),
          contentDescription = null,
          contentScale = ContentScale.Crop,
          modifier =
            Modifier
              .fillMaxSize()
              .graphicsLayer {
                scaleX = 1.18f
                scaleY = 1.18f
                alpha = 0.22f
              }
              .blur(radius = 12.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle),
        )
      }

      // Clear obsidian glass depth wash (keeps frame clean, sharp, and dark)
      Box(
        modifier =
          Modifier
            .fillMaxSize()
            .background(
              Brush.verticalGradient(
                colors = listOf(
                  MioColors.GlassBarFill,
                  MioColors.PureBlack.copy(alpha = 0.56f),
                )
              )
            ),
      )

      content()
    }
  }
}

private fun interpolatePiecewise(
  value: Float,
  inputRange: FloatArray,
  outputRange: FloatArray,
): Float {
  if (inputRange.isEmpty() || inputRange.size != outputRange.size) return 0f
  if (value <= inputRange.first()) return outputRange.first()
  if (value >= inputRange.last()) return outputRange.last()

  for (i in 0 until inputRange.lastIndex) {
    val startIn = inputRange[i]
    val endIn = inputRange[i + 1]
    if (value in startIn..endIn) {
      val span = endIn - startIn
      if (span == 0f) return outputRange[i + 1]
      val fraction = (value - startIn) / span
      return outputRange[i] + fraction * (outputRange[i + 1] - outputRange[i])
    }
  }
  return outputRange.last()
}