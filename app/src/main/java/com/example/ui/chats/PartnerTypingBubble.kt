package com.example.ui.chats

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.ui.theme.MioColors
import com.example.ui.theme.MioMotion
import com.example.ui.theme.MioSpacing
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos

/**
 * Left-aligned WhatsApp-style thought-bubble typing indicator shown at the bottom-left
 * of the conversation thread whenever the partner is actively typing.
 */
@Composable
internal fun PartnerTypingIndicatorBubble(
  partnerName: String,
  useWallpaperMode: Boolean,
  modifier: Modifier = Modifier,
) {
  val enterScale = remember { Animatable(0.86f) }
  val enterAlpha = remember { Animatable(0f) }

  LaunchedEffect(Unit) {
    launch {
      enterScale.animateTo(
        targetValue = 1f,
        animationSpec = tween(durationMillis = MioMotion.typingBubbleEnterMs, easing = FastOutSlowInEasing),
      )
    }
    launch {
      enterAlpha.animateTo(
        targetValue = 1f,
        animationSpec = tween(durationMillis = MioMotion.typingBubbleEnterMs, easing = FastOutSlowInEasing),
      )
    }
  }

  val infiniteTransition = rememberInfiniteTransition(label = "partner_typing_indicator")
  val cycleProgress by infiniteTransition.animateFloat(
    initialValue = 0f,
    targetValue = 1f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = MioMotion.typingDotCycleMs, easing = LinearEasing),
      repeatMode = RepeatMode.Restart,
    ),
    label = "partner_typing_dot_phase",
  )

  val bubbleColor = if (useWallpaperMode) {
    MioColors.WallpaperReceivedBubble
  } else {
    MioColors.PureBlackReceivedBubble
  }
  val restDotColor = if (useWallpaperMode) {
    MioColors.BubbleTimestamp.copy(alpha = 0.45f)
  } else {
    MioColors.MutedText.copy(alpha = 0.42f)
  }
  val activeDotColor = MioColors.PrimaryText.copy(alpha = 0.95f)

  val capsulePath = remember { Path() }
  val tailCirclePath = remember { Path() }
  val mergedBubblePath = remember { Path() }

  val accessibilityLabel = if (partnerName.isNotBlank()) {
    "$partnerName is typing"
  } else {
    "Partner is typing"
  }

  Box(
    modifier = modifier
      .fillMaxWidth()
      .padding(top = 2.dp),
    contentAlignment = Alignment.CenterStart,
  ) {
    Canvas(
      modifier = Modifier
        .size(
          width = MioSpacing.typingBubbleTotalWidth,
          height = MioSpacing.typingBubbleTotalHeight,
        )
        .graphicsLayer {
          scaleX = enterScale.value
          scaleY = enterScale.value
          alpha = enterAlpha.value
          transformOrigin = TransformOrigin(0.08f, 0.92f)
        }
        .semantics { contentDescription = accessibilityLabel }
        .testTag("partner_typing_bubble"),
    ) {
      val capsuleLeft = MioSpacing.typingBubbleTailOffset.toPx()
      val capsuleTop = 0f
      val capsuleRight = capsuleLeft + MioSpacing.typingBubbleWidth.toPx()
      val capsuleBottom = MioSpacing.typingBubbleHeight.toPx()
      val capsuleRadius = MioSpacing.typingBubbleHeight.toPx() / 2f

      val largeTailCenter = Offset(x = 13.dp.toPx(), y = 31.dp.toPx())
      val largeTailRadius = 5.5.dp.toPx()

      val smallTailCenter = Offset(x = 4.5.dp.toPx(), y = 40.dp.toPx())
      val smallTailRadius = 3.dp.toPx()

      // Union the pill and primary tail circle so translucent wallpaper bubbles render seamlessly
      capsulePath.reset()
      capsulePath.addRoundRect(
        RoundRect(
          left = capsuleLeft,
          top = capsuleTop,
          right = capsuleRight,
          bottom = capsuleBottom,
          cornerRadius = CornerRadius(capsuleRadius, capsuleRadius),
        )
      )
      tailCirclePath.reset()
      tailCirclePath.addOval(Rect(center = largeTailCenter, radius = largeTailRadius))
      mergedBubblePath.reset()
      mergedBubblePath.op(capsulePath, tailCirclePath, PathOperation.Union)

      drawPath(path = mergedBubblePath, color = bubbleColor)
      drawCircle(color = bubbleColor, radius = smallTailRadius, center = smallTailCenter)

      // Three staggered dots animating left-to-right inside the capsule
      val centerX = (capsuleLeft + capsuleRight) / 2f
      val centerY = (capsuleTop + capsuleBottom) / 2f
      val dotStepPx = MioSpacing.typingDotCenterStep.toPx()
      val baseDotRadius = MioSpacing.typingDotDiameter.toPx() / 2f
      val bouncePx = MioSpacing.typingDotBounceDp.toPx()

      for (index in 0..2) {
        val peakPhase = 0.22f + index * 0.22f
        val rawDist = abs(cycleProgress - peakPhase)
        val wrappedDist = minOf(rawDist, 1f - rawDist)
        val pulseWindow = 0.22f
        val linear = (1f - (wrappedDist / pulseWindow)).coerceIn(0f, 1f)
        val wave = (1f - cos(linear * PI).toFloat()) * 0.5f

        val dotX = centerX + (index - 1) * dotStepPx
        val dotY = centerY - bouncePx * wave
        val dotRadius = baseDotRadius * (0.90f + 0.16f * wave)
        val dotColor = lerp(restDotColor, activeDotColor, wave)

        drawCircle(
          color = dotColor,
          radius = dotRadius,
          center = Offset(dotX, dotY),
        )
      }
    }
  }
}
