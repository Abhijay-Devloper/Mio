package com.example.ui.chats

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import com.example.core.config.CatMood
import com.example.core.config.MioCopy
import com.example.data.model.ChatMessage
import com.example.data.model.MessageContent
import com.example.data.model.ReplyQuote
import com.example.ui.components.MoodCatArtwork
import com.example.ui.components.rememberCachedThumbnailRequest
import com.example.ui.theme.MioColors
import com.example.ui.theme.MioMotion
import com.example.ui.theme.MioRadii
import com.example.ui.theme.MioSpacing
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

internal data class MorphingSendFlight(
  val id: Long,
  val text: String,
  val mood: CatMood?,
  val replyQuote: ReplyQuote?,
  val sourceRectInRoot: Rect,
  val sourceTextOffsetXPx: Float,
  val sentAtMs: Long,
  val provisionalTargetRectInRoot: Rect,
) {
  var matchedMessageId by mutableStateOf<String?>(null)
  var matchedTimestampMs by mutableLongStateOf(sentAtMs)
  var liveTargetRectInRoot by mutableStateOf<Rect?>(null)
  var animationCompleted by mutableStateOf(false)
}

internal class WaterDropFlightController {
  private var nextFlightId = 1L
  private val seenMyMessageIds = HashSet<String>()
  private var initializedSeenIds = false

  val activeFlights = mutableStateListOf<MorphingSendFlight>()
  val bubbleBoundsByMessageId = mutableStateMapOf<String, Rect>()

  val hiddenMessageIds: Set<String>
    get() = activeFlights.mapNotNullTo(HashSet()) { it.matchedMessageId }

  fun computeHiddenMessageIds(messages: List<ChatMessage>, myUid: String): Set<String> {
    if (activeFlights.isEmpty()) return emptySet()
    val hidden = HashSet<String>(activeFlights.size)
    val unmatchedFlights = ArrayList<MorphingSendFlight>()
    for (flight in activeFlights) {
      val matched = flight.matchedMessageId
      if (matched != null) {
        hidden.add(matched)
      } else {
        unmatchedFlights.add(flight)
      }
    }
    if (unmatchedFlights.isNotEmpty()) {
      for (msg in messages) {
        if (msg.senderUid == myUid && msg.id !in seenMyMessageIds) {
          val idx = unmatchedFlights.indexOfFirst { flightMatchesMessage(it, msg) }
          if (idx >= 0) {
            hidden.add(msg.id)
            unmatchedFlights.removeAt(idx)
            if (unmatchedFlights.isEmpty()) break
          }
        }
      }
    }
    return hidden
  }

  fun seedExistingMessages(messages: List<ChatMessage>, myUid: String) {
    if (!initializedSeenIds) {
      messages.forEach { msg ->
        if (msg.senderUid == myUid) seenMyMessageIds.add(msg.id)
      }
      initializedSeenIds = true
    }
  }

  fun launchFlight(
    text: String,
    mood: CatMood?,
    replyQuote: ReplyQuote?,
    sourceRectInRoot: Rect,
    sourceTextOffsetXPx: Float,
    listViewportRectInRoot: Rect,
    densityScale: Float,
  ): MorphingSendFlight {
    val trimmed = text.trim()
    val provisionalRect = computeProvisionalTargetRect(
      sourceRect = sourceRectInRoot,
      listViewportRect = listViewportRectInRoot,
      densityScale = densityScale,
    )
    val flight = MorphingSendFlight(
      id = nextFlightId++,
      text = trimmed,
      mood = mood,
      replyQuote = replyQuote,
      sourceRectInRoot = sourceRectInRoot,
      sourceTextOffsetXPx = sourceTextOffsetXPx,
      sentAtMs = System.currentTimeMillis(),
      provisionalTargetRectInRoot = provisionalRect,
    )
    activeFlights.add(flight)
    return flight
  }

  fun onMessagesUpdated(messages: List<ChatMessage>, myUid: String) {
    if (!initializedSeenIds) {
      seedExistingMessages(messages, myUid)
    }

    val newOutgoing = messages.filter { msg ->
      msg.senderUid == myUid && msg.id !in seenMyMessageIds
    }

    if (activeFlights.isEmpty()) {
      newOutgoing.forEach { seenMyMessageIds.add(it.id) }
      return
    }

    for (msg in newOutgoing) {
      val matchingFlight = activeFlights.firstOrNull { flight ->
        flight.matchedMessageId == null && flightMatchesMessage(flight, msg)
      }
      if (matchingFlight != null) {
        matchingFlight.matchedMessageId = msg.id
        matchingFlight.matchedTimestampMs = msg.timestampMs
        bubbleBoundsByMessageId[msg.id]?.let { bounds ->
          matchingFlight.liveTargetRectInRoot = bounds
        }
      }
      seenMyMessageIds.add(msg.id)
    }
  }

  fun reportBubbleBounds(messageId: String, boundsInRoot: Rect) {
    if (boundsInRoot.width <= 0f || boundsInRoot.height <= 0f) return
    bubbleBoundsByMessageId[messageId] = boundsInRoot
    activeFlights.forEach { flight ->
      if (flight.matchedMessageId == messageId) {
        flight.liveTargetRectInRoot = boundsInRoot
      }
    }
  }

  fun tryCompleteFlight(flightId: Long) {
    val flight = activeFlights.firstOrNull { it.id == flightId } ?: return
    flight.animationCompleted = true
    if (flight.matchedMessageId != null) {
      activeFlights.removeAll { it.id == flightId }
    }
  }

  fun forceExpireFlight(flightId: Long) {
    activeFlights.removeAll { it.id == flightId }
  }

  fun checkSwapReady() {
    activeFlights.removeAll { it.animationCompleted && it.matchedMessageId != null }
  }

  private fun flightMatchesMessage(flight: MorphingSendFlight, msg: ChatMessage): Boolean {
    return when (val content = msg.content) {
      is MessageContent.Text -> flight.mood == null && content.body == flight.text
      is MessageContent.Mood -> flight.mood == content.mood && content.caption == flight.text
      is MessageContent.Voice -> false
    }
  }

  private fun computeProvisionalTargetRect(
    sourceRect: Rect,
    listViewportRect: Rect,
    densityScale: Float,
  ): Rect {
    val horizontalPadPx = 16f * densityScale
    val bottomGapPx = 10f * densityScale
    val right = if (listViewportRect.width > 0f) {
      listViewportRect.right - horizontalPadPx
    } else {
      sourceRect.right
    }
    val bottom = if (listViewportRect.height > 0f) {
      listViewportRect.bottom - bottomGapPx
    } else {
      sourceRect.top - bottomGapPx
    }
    val width = sourceRect.width.coerceAtLeast(80f * densityScale)
    val height = sourceRect.height.coerceAtLeast(42f * densityScale)
    return Rect(
      left = right - width,
      top = bottom - height,
      right = right,
      bottom = bottom,
    )
  }
}

@Composable
internal fun WaterDropSendOverlay(
  controller: WaterDropFlightController,
  useWallpaperMode: Boolean,
  modifier: Modifier = Modifier,
) {
  var overlayOriginInRoot by remember { mutableStateOf(Offset.Zero) }

  LaunchedEffect(controller.activeFlights.map { it.matchedMessageId }) {
    controller.checkSwapReady()
  }

  Box(
    modifier = modifier
      .fillMaxSize()
      .onGloballyPositioned { coords ->
        if (coords.isAttached) {
          overlayOriginInRoot = coords.positionInRoot()
        }
      },
  ) {
    for (flight in controller.activeFlights) {
      key(flight.id) {
        WaterDropFlightItem(
          flight = flight,
          overlayOriginInRoot = overlayOriginInRoot,
          useWallpaperMode = useWallpaperMode,
          onAnimationFinished = { controller.tryCompleteFlight(flight.id) },
          onSafetyTimeout = { controller.forceExpireFlight(flight.id) },
        )
      }
    }
  }
}

@Composable
private fun WaterDropFlightItem(
  flight: MorphingSendFlight,
  overlayOriginInRoot: Offset,
  useWallpaperMode: Boolean,
  onAnimationFinished: () -> Unit,
  onSafetyTimeout: () -> Unit,
) {
  val progressAnim = remember { Animatable(0f) }

  LaunchedEffect(flight.id) {
    // Wait until the newly inserted outgoing bubble in LazyColumn has reported its exact
    // root coordinates so the full 0f -> 1f flight travels directly to its final resting spot.
    withTimeoutOrNull(450L) {
      snapshotFlow { flight.liveTargetRectInRoot }
        .first { it != null && it.width > 0f && it.height > 0f }
    }
    progressAnim.animateTo(
      targetValue = 1f,
      animationSpec = tween(
        durationMillis = MioMotion.waterDropMorphMs,
        easing = FastOutSlowInEasing,
      ),
    )
    onAnimationFinished()
    // Safety guard if Room emission was delayed or failed so no flying bubble can ever linger
    delay(450L)
    onSafetyTimeout()
  }

  val t = progressAnim.value.coerceIn(0f, 1f)
  val density = LocalDensity.current
  val sourceRect = flight.sourceRectInRoot.translate(-overlayOriginInRoot)
  val targetRect = (flight.liveTargetRectInRoot ?: flight.provisionalTargetRectInRoot)
    .translate(-overlayOriginInRoot)

  if (sourceRect.width <= 0f || sourceRect.height <= 0f) return

  // Full-distance continuous interpolation from composer pill bounds to target bubble bounds
  val currentLeft = lerpFloat(sourceRect.left, targetRect.left, t)
  val currentTop = lerpFloat(sourceRect.top, targetRect.top, t)
  val currentWidth = lerpFloat(sourceRect.width, targetRect.width, t)
  val currentHeight = lerpFloat(sourceRect.height, targetRect.height, t)

  val currentWidthDp = with(density) { currentWidth.toDp() }
  val currentHeightDp = with(density) { currentHeight.toDp() }

  // Corner radii morph smoothly from composer pill (height/2) -> sent bubble (20dp / 6dp)
  val sourceRadiusDp = with(density) { (sourceRect.height / 2f).toDp() }
  val topStartRadius = lerp(sourceRadiusDp, MioRadii.bubble, t)
  val topEndRadius = lerp(sourceRadiusDp, MioRadii.bubble, t)
  val bottomStartRadius = lerp(sourceRadiusDp, MioRadii.bubble, t)
  val bottomEndRadius = lerp(sourceRadiusDp, MioRadii.bubbleGrouped, t)

  val dropletShape = RoundedCornerShape(
    topStart = topStartRadius.coerceAtLeast(0.dp),
    topEnd = topEndRadius.coerceAtLeast(0.dp),
    bottomStart = bottomStartRadius.coerceAtLeast(0.dp),
    bottomEnd = bottomEndRadius.coerceAtLeast(0.dp),
  )

  val targetColor = if (useWallpaperMode) {
    MioColors.WallpaperSentBubble
  } else {
    MioColors.PureBlackSentBubbleFill
  }
  val currentColor = lerp(MioColors.ComposerPillFill, targetColor, t)
  val borderAlpha = (1f - t * 2.2f).coerceIn(0f, 1f)

  val sourceTextStartDp = with(density) { flight.sourceTextOffsetXPx.toDp() }
  val horizontalPaddingStart = lerp(sourceTextStartDp.coerceAtLeast(14.dp), 14.dp, t)
  val horizontalPaddingEnd = 14.dp
  val sourceTopPadDp = if (sourceRect.height <= with(density) { 58.dp.toPx() }) 15.dp else 10.dp
  val verticalPadding = lerp(sourceTopPadDp, 10.dp, t)

  val bubbleExtrasAlpha = ((t - 0.55f) / 0.40f).coerceIn(0f, 1f)
  val formattedTime = remember(flight.matchedTimestampMs) {
    SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(flight.matchedTimestampMs))
  }

  Surface(
    shape = dropletShape,
    color = currentColor,
    border = if (borderAlpha > 0.01f) {
      BorderStroke(1.dp, MioColors.ComposerPillBorder.copy(alpha = borderAlpha))
    } else {
      null
    },
    modifier = Modifier
      .offset { IntOffset(currentLeft.roundToInt(), currentTop.roundToInt()) }
      .size(width = currentWidthDp, height = currentHeightDp)
      .clip(dropletShape)
      .testTag("flying_send_bubble_${flight.id}"),
  ) {
    val quote = flight.replyQuote
    if (quote != null) {
      Box(modifier = Modifier.fillMaxSize()) {
        if (bubbleExtrasAlpha > 0.01f) {
          Surface(
            shape = RoundedCornerShape(MioRadii.sm),
            color = Color.Black.copy(alpha = 0.35f * bubbleExtrasAlpha),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f * bubbleExtrasAlpha)),
            modifier = Modifier
              .align(Alignment.TopStart)
              .fillMaxWidth()
              .padding(top = 8.dp, start = 8.dp, end = 8.dp)
              .alpha(bubbleExtrasAlpha),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = MioSpacing.xs, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(MioSpacing.xs),
            ) {
              if (!quote.storyImageUrl.isNullOrBlank()) {
                coil.compose.AsyncImage(
                  model = rememberCachedThumbnailRequest(
                    url = quote.storyImageUrl.orEmpty(),
                    widthDp = 38.dp,
                    heightDp = 38.dp,
                  ),
                  contentDescription = MioCopy.STORY_REPLY_PREFIX,
                  contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                  modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MioColors.PureBlack),
                )
              }
              Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                  text = quote.senderName,
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                  color = MioColors.RoseAccent,
                )
                Text(
                  text = quote.snippet,
                  style = MaterialTheme.typography.labelMedium,
                  color = MioColors.PrimaryText.copy(alpha = 0.85f),
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
        }
        Box(modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth()) {
          FlightBubbleBody(
            flight = flight,
            horizontalPaddingStart = horizontalPaddingStart,
            horizontalPaddingEnd = horizontalPaddingEnd,
            verticalPadding = verticalPadding,
            bubbleExtrasAlpha = bubbleExtrasAlpha,
            formattedTime = formattedTime,
            useWallpaperMode = useWallpaperMode,
          )
        }
      }
    } else {
      FlightBubbleBody(
        flight = flight,
        horizontalPaddingStart = horizontalPaddingStart,
        horizontalPaddingEnd = horizontalPaddingEnd,
        verticalPadding = verticalPadding,
        bubbleExtrasAlpha = bubbleExtrasAlpha,
        formattedTime = formattedTime,
        useWallpaperMode = useWallpaperMode,
      )
    }
  }
}

@Composable
private fun FlightBubbleBody(
  flight: MorphingSendFlight,
  horizontalPaddingStart: androidx.compose.ui.unit.Dp,
  horizontalPaddingEnd: androidx.compose.ui.unit.Dp,
  verticalPadding: androidx.compose.ui.unit.Dp,
  bubbleExtrasAlpha: Float,
  formattedTime: String,
  useWallpaperMode: Boolean,
) {
  if (flight.mood != null) {
    val mood = flight.mood
    Column(
      modifier = Modifier.padding(
        start = horizontalPaddingStart,
        end = horizontalPaddingEnd,
        top = verticalPadding,
        bottom = verticalPadding,
      ),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MioSpacing.sm),
      ) {
        MoodCatArtwork(
          mood = mood,
          size = 44.dp,
          modifier = Modifier.alpha(bubbleExtrasAlpha.coerceAtLeast(0.25f)),
        )
        Column(modifier = Modifier.weight(1f, fill = false)) {
          if (bubbleExtrasAlpha > 0.01f) {
            Text(
              text = "${mood.label} Cat",
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
              color = mood.accentColor,
              modifier = Modifier.alpha(bubbleExtrasAlpha),
            )
          }
          Text(
            text = flight.text.ifBlank { mood.tagline },
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
            color = Color.White,
            maxLines = Int.MAX_VALUE,
            overflow = TextOverflow.Clip,
          )
        }
      }
      Spacer(Modifier.height(4.dp))
      Text(
        text = formattedTime,
        style = MaterialTheme.typography.labelSmall.copy(
          fontSize = 11.sp,
          color = if (useWallpaperMode) MioColors.BubbleTimestamp else MioColors.MutedText,
        ),
        modifier = Modifier
          .align(Alignment.End)
          .alpha(bubbleExtrasAlpha),
      )
    }
  } else {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(
          start = horizontalPaddingStart,
          end = horizontalPaddingEnd,
          top = verticalPadding,
          bottom = verticalPadding,
        ),
      verticalAlignment = Alignment.Bottom,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = flight.text,
        style = MaterialTheme.typography.bodyLarge.copy(
          fontSize = 15.sp,
          lineHeight = 21.sp,
        ),
        color = Color.White,
        maxLines = Int.MAX_VALUE,
        overflow = TextOverflow.Clip,
        modifier = Modifier.weight(1f, fill = false),
      )
      Text(
        text = formattedTime,
        style = MaterialTheme.typography.labelSmall.copy(
          fontSize = 11.sp,
          color = if (useWallpaperMode) MioColors.BubbleTimestamp else MioColors.MutedText,
        ),
        modifier = Modifier
          .padding(bottom = 1.dp)
          .alpha(bubbleExtrasAlpha),
      )
    }
  }
}

private fun lerpFloat(start: Float, stop: Float, fraction: Float): Float {
  return start + (stop - start) * fraction
}
