package com.example.ui.chats

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.delete
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.example.core.config.MioConstants
import com.example.ui.theme.MioColors
import com.example.ui.theme.MioMotion
import java.text.BreakIterator
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

private val TypingFadeEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

internal data class CharFadeRun(
  val id: Long,
  val startOffset: Int,
  val endOffset: Int,
  var startTimeNanos: Long = -1L,
  val durationMs: Long = MioMotion.typingCharFadeMs.toLong(),
)

internal data class TextDiffEdit(
  val rawStart: Int,
  val rawAddedEnd: Int,
  val removedLen: Int,
)

/**
 * Computes the minimal changed UTF-16 span between [previous] and [current] without splitting
 * UTF-16 surrogate pairs.
 */
internal fun computeTextDiffEdit(previous: String, current: String): TextDiffEdit {
  if (previous == current) return TextDiffEdit(0, 0, 0)
  val prevLen = previous.length
  val currLen = current.length
  val minLen = min(prevLen, currLen)

  var prefix = 0
  while (prefix < minLen && previous[prefix] == current[prefix]) {
    prefix++
  }
  if (prefix > 0 && prefix < currLen && Character.isLowSurrogate(current[prefix]) && Character.isHighSurrogate(current[prefix - 1])) {
    prefix--
  }
  if (prefix > 0 && prefix < prevLen && Character.isLowSurrogate(previous[prefix]) && Character.isHighSurrogate(previous[prefix - 1])) {
    prefix--
  }

  var suffix = 0
  val maxSuffix = minLen - prefix
  while (suffix < maxSuffix && previous[prevLen - 1 - suffix] == current[currLen - 1 - suffix]) {
    suffix++
  }
  if (suffix > 0) {
    val currSplit = currLen - suffix
    val prevSplit = prevLen - suffix
    if ((currSplit in 1 until currLen && Character.isLowSurrogate(current[currSplit]) && Character.isHighSurrogate(current[currSplit - 1])) ||
      (prevSplit in 1 until prevLen && Character.isLowSurrogate(previous[prevSplit]) && Character.isHighSurrogate(previous[prevSplit - 1]))
    ) {
      suffix--
    }
  }

  return TextDiffEdit(
    rawStart = prefix,
    rawAddedEnd = currLen - suffix,
    removedLen = prevLen - prefix - suffix,
  )
}

/**
 * Expands [rawStart, rawEnd) to whole visual grapheme + Indic conjunct cluster boundaries so we
 * never split emoji ZWJ sequences, variation selectors, skin-tone modifiers, or Hindi/Devanagari
 * virama conjuncts and matras.
 */
internal fun expandToVisualClusterRange(text: String, rawStart: Int, rawEnd: Int): IntRange {
  if (text.isEmpty() || rawStart >= rawEnd) return rawStart until rawStart
  val clampedStart = rawStart.coerceIn(0, text.length)
  val clampedEnd = rawEnd.coerceIn(clampedStart, text.length)
  if (clampedStart == clampedEnd) return clampedStart until clampedEnd

  val boundaries = collectClusterBoundaries(text)
  var start = findPrecedingOrEqualBoundary(boundaries, clampedStart)
  var end = findFollowingOrEqualBoundary(boundaries, clampedEnd)

  // Merge backward across Indic virama/halant, ZWJ, ZWNJ, variation selectors, and combining marks
  var changed = true
  while (changed) {
    changed = false
    if (start > 0) {
      val chAtStart = text[start]
      val chBeforeStart = text[start - 1]
      if (isTrailingJoinerOrMark(chAtStart) || isClusterLinker(chBeforeStart)) {
        start = findPrecedingOrEqualBoundary(boundaries, start - 1)
        changed = true
      }
    }
    if (end < text.length) {
      val chAtEnd = text[end]
      val chBeforeEnd = text[end - 1]
      if (isTrailingJoinerOrMark(chAtEnd) || isClusterLinker(chBeforeEnd)) {
        end = findFollowingOrEqualBoundary(boundaries, end + 1)
        changed = true
      }
    }
  }

  return start until end
}

private fun collectClusterBoundaries(text: String): IntArray {
  // Prefer ICU BreakIterator on Android (handles full Unicode extended grapheme clusters);
  // fall back to java.text.BreakIterator in plain JVM unit tests where android.icu is stubbed.
  val positions = ArrayList<Int>(text.length + 2)
  val icuWorked = try {
    val icu = android.icu.text.BreakIterator.getCharacterInstance(Locale.getDefault())
    icu.setText(text)
    var b = icu.first()
    while (b != android.icu.text.BreakIterator.DONE) {
      positions.add(b)
      b = icu.next()
    }
    true
  } catch (_: Throwable) {
    false
  }

  if (!icuWorked) {
    positions.clear()
    val jvm = BreakIterator.getCharacterInstance(Locale.getDefault())
    jvm.setText(text)
    var b = jvm.first()
    while (b != BreakIterator.DONE) {
      positions.add(b)
      b = jvm.next()
    }
  }

  if (positions.isEmpty()) {
    return intArrayOf(0, text.length)
  }
  return positions.toIntArray()
}

private fun findPrecedingOrEqualBoundary(boundaries: IntArray, offset: Int): Int {
  var result = 0
  for (b in boundaries) {
    if (b <= offset) result = b else break
  }
  return result
}

private fun findFollowingOrEqualBoundary(boundaries: IntArray, offset: Int): Int {
  for (b in boundaries) {
    if (b >= offset) return b
  }
  return boundaries.lastOrNull() ?: offset
}

private fun isClusterLinker(ch: Char): Boolean {
  return ch == '\u200D' || // Zero-Width Joiner (emoji ZWJ & Devanagari half-forms)
    ch == '\u094D' ||      // Devanagari Virama (Halant)
    ch == '\u09CD' ||      // Bengali Virama
    ch == '\u0A4D' ||      // Gurmukhi Virama
    ch == '\u0ACD' ||      // Gujarati Virama
    ch == '\u0B4D' ||      // Oriya Virama
    ch == '\u0BCD' ||      // Tamil Virama
    ch == '\u0C4D' ||      // Telugu Virama
    ch == '\u0CCD' ||      // Kannada Virama
    ch == '\u0D4D'         // Malayalam Virama
}

private fun isTrailingJoinerOrMark(ch: Char): Boolean {
  val type = Character.getType(ch)
  if (type == Character.NON_SPACING_MARK.toInt() ||
    type == Character.COMBINING_SPACING_MARK.toInt() ||
    type == Character.ENCLOSING_MARK.toInt()
  ) {
    return true
  }
  return ch == '\u200D' || ch == '\u200C' || ch in '\uFE00'..'\uFE0F' || Character.isLowSurrogate(ch)
}

internal class TypingFadeController(
  private val durationMs: Long = MioMotion.typingCharFadeMs.toLong(),
) {
  private var nextId = 1L
  var lastText: String = ""
    private set
  val runs = mutableListOf<CharFadeRun>()
  var hasActiveRuns by mutableStateOf(false)
    private set
  var frameClockNanos by mutableLongStateOf(0L)

  fun reset(initialText: String = "") {
    lastText = initialText
    runs.clear()
    hasActiveRuns = false
  }

  fun onTextChanged(newText: String) {
    if (newText == lastText) return
    val oldText = lastText
    lastText = newText

    if (newText.isEmpty()) {
      runs.clear()
      hasActiveRuns = false
      return
    }

    val diff = computeTextDiffEdit(oldText, newText)
    val delta = (diff.rawAddedEnd - diff.rawStart) - diff.removedLen
    val addedRange = if (diff.rawAddedEnd > diff.rawStart) {
      expandToVisualClusterRange(newText, diff.rawStart, diff.rawAddedEnd)
    } else {
      diff.rawStart until diff.rawStart
    }

    // Shift or prune existing active runs without dropping unaffected earlier fades.
    val iterator = runs.listIterator()
    while (iterator.hasNext()) {
      val run = iterator.next()
      when {
        run.endOffset <= diff.rawStart -> {
          // If an incoming matra/virama merged backward into this run, trim or supersede overlap.
          if (!addedRange.isEmpty() && run.endOffset > addedRange.first) {
            if (run.startOffset < addedRange.first) {
              iterator.set(run.copy(endOffset = addedRange.first))
            } else {
              iterator.remove()
            }
          }
        }
        run.startOffset >= diff.rawStart + diff.removedLen -> {
          val shiftedStart = (run.startOffset + delta).coerceIn(0, newText.length)
          val shiftedEnd = (run.endOffset + delta).coerceIn(shiftedStart, newText.length)
          if (shiftedStart < shiftedEnd) {
            iterator.set(run.copy(startOffset = shiftedStart, endOffset = shiftedEnd))
          } else {
            iterator.remove()
          }
        }
        else -> {
          iterator.remove()
        }
      }
    }

    if (!addedRange.isEmpty()) {
      val addedSlice = newText.substring(addedRange.first, addedRange.last + 1)
      if (addedSlice.any { !it.isWhitespace() }) {
        runs.add(
          CharFadeRun(
            id = nextId++,
            startOffset = addedRange.first,
            endOffset = addedRange.last + 1,
            startTimeNanos = -1L,
            durationMs = durationMs,
          )
        )
      }
    }

    hasActiveRuns = runs.isNotEmpty()
  }

  fun stepFrame(frameNanos: Long) {
    frameClockNanos = frameNanos
    val iterator = runs.listIterator()
    while (iterator.hasNext()) {
      val run = iterator.next()
      if (run.startTimeNanos < 0L) {
        run.startTimeNanos = frameNanos
      } else {
        val elapsedNanos = frameNanos - run.startTimeNanos
        if (elapsedNanos >= run.durationMs * 1_000_000L) {
          iterator.remove()
        }
      }
    }
    hasActiveRuns = runs.isNotEmpty()
  }

  fun alphaForRun(run: CharFadeRun): Float {
    if (run.startTimeNanos < 0L) return 0f
    val elapsedMs = ((frameClockNanos - run.startTimeNanos).coerceAtLeast(0L)) / 1_000_000f
    val linear = (elapsedMs / run.durationMs.toFloat()).coerceIn(0f, 1f)
    return TypingFadeEasing.transform(linear)
  }
}

/**
 * Multi-line chat input built on Compose's [BasicTextField] with [TextFieldState] so cursor
 * placement, selection, IME autocorrect composition, emoji clusters, and Hindi Devanagari shaping
 * stay 100% native while newly typed grapheme/syllable clusters fade in smoothly over ~200 ms.
 */
@Composable
fun TypingFadeTextField(
  state: TextFieldState,
  textStyle: TextStyle,
  modifier: Modifier = Modifier,
  maxLength: Int = MioConstants.MAX_MESSAGE_LENGTH,
  maxLines: Int = 4,
  maskColor: Color = MioColors.ComposerPillFill,
  cursorBrush: Brush = SolidColor(MioColors.RoseAccent),
  scrollState: ScrollState = rememberScrollState(),
  onTextChanged: (String) -> Unit,
) {
  val controller = remember { TypingFadeController() }
  var latestLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
  var isFocused by remember { mutableStateOf(false) }
  var lastNotifiedText by remember { mutableStateOf(state.text.toString()) }

  val currentText = state.text.toString()

  // Synchronously detect edits before Layout/Draw on the same frame so newly typed glyphs
  // never flash at full opacity for 1 frame before fading in.
  SideEffect {
    controller.onTextChanged(currentText)
    if (currentText != lastNotifiedText) {
      lastNotifiedText = currentText
      onTextChanged(currentText)
    }
  }

  LaunchedEffect(controller.hasActiveRuns) {
    if (!controller.hasActiveRuns) return@LaunchedEffect
    while (controller.hasActiveRuns) {
      withFrameNanos { frameNanos ->
        controller.stepFrame(frameNanos)
      }
    }
  }

  val lengthGuardTransformation = remember(maxLength) {
    InputTransformation {
      if (length > maxLength) {
        delete(maxLength, length)
      }
    }
  }

  BasicTextField(
    state = state,
    inputTransformation = lengthGuardTransformation,
    textStyle = textStyle,
    keyboardOptions = KeyboardOptions(
      capitalization = KeyboardCapitalization.Sentences,
    ),
    lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 1, maxHeightInLines = maxLines),
    scrollState = scrollState,
    cursorBrush = cursorBrush,
    onTextLayout = { getResult ->
      latestLayout = getResult()
    },
    modifier = modifier
      .onFocusChanged { isFocused = it.isFocused }
      .drawWithContent {
        drawContent()
        // Read frameClockNanos inside DrawScope so only the Draw phase runs during the 200ms fade.
        @Suppress("UNUSED_VARIABLE")
        val tick = controller.frameClockNanos
        val runs = controller.runs
        val layout = latestLayout
        val drawnText = state.text.toString()
        if (runs.isEmpty() || layout == null || layout.layoutInput.text.text != drawnText) {
          return@drawWithContent
        }

        val scrollY = scrollState.value.toFloat()
        val selection = state.selection
        val cursorMarginPx = 1.dp.toPx()
        val cursorRect = if (isFocused && selection.collapsed && drawnText.isNotEmpty()) {
          val safeCursor = selection.start.coerceIn(0, drawnText.length)
          val rawCursor = layout.getCursorRect(safeCursor)
          Rect(
            left = rawCursor.left - cursorMarginPx,
            top = rawCursor.top - scrollY,
            right = rawCursor.right + cursorMarginPx,
            bottom = rawCursor.bottom - scrollY,
          )
        } else {
          null
        }

        clipRect(0f, 0f, size.width, size.height) {
          if (cursorRect != null) {
            clipRect(
              left = cursorRect.left,
              top = cursorRect.top,
              right = cursorRect.right,
              bottom = cursorRect.bottom,
              clipOp = ClipOp.Difference,
            ) {
              drawFadeMasks(
                layout = layout,
                drawnText = drawnText,
                runs = runs,
                controller = controller,
                scrollY = scrollY,
                maskColor = maskColor,
              )
            }
          } else {
            drawFadeMasks(
              layout = layout,
              drawnText = drawnText,
              runs = runs,
              controller = controller,
              scrollY = scrollY,
              maskColor = maskColor,
            )
          }
        }
      },
  )
}

private fun DrawScope.drawFadeMasks(
  layout: TextLayoutResult,
  drawnText: String,
  runs: List<CharFadeRun>,
  controller: TypingFadeController,
  scrollY: Float,
  maskColor: Color,
) {
  val textLen = layout.layoutInput.text.length
  for (i in runs.indices) {
    val run = runs[i]
    val alpha = controller.alphaForRun(run)
    val coverAlpha = (1f - alpha).coerceIn(0f, 1f)
    if (coverAlpha <= 0.01f) continue

    val start = run.startOffset.coerceIn(0, textLen)
    val end = run.endOffset.coerceIn(start, textLen)
    if (start >= end) continue

    val lineRects = computePerLineTextRects(layout, drawnText, start, end, scrollY)
    for (r in lineRects) {
      if (r.bottom <= 0f || r.top >= size.height) continue
      drawRect(
        color = maskColor.copy(alpha = coverAlpha),
        topLeft = r.topLeft,
        size = r.size,
      )
    }
  }
}

private fun computePerLineTextRects(
  layout: TextLayoutResult,
  text: String,
  startOffset: Int,
  endOffset: Int,
  scrollY: Float,
): List<Rect> {
  val maxLen = minOf(text.length, layout.layoutInput.text.length)
  if (maxLen <= 0 || layout.lineCount <= 0) return emptyList()
  val safeStart = startOffset.coerceIn(0, maxLen)
  val safeEnd = endOffset.coerceIn(safeStart, maxLen)
  if (safeStart >= safeEnd) return emptyList()
  val result = ArrayList<Rect>(2)
  var currentLine = -1
  var minLeft = Float.POSITIVE_INFINITY
  var minTop = Float.POSITIVE_INFINITY
  var maxRight = Float.NEGATIVE_INFINITY
  var maxBottom = Float.NEGATIVE_INFINITY

  fun flushLine() {
    if (currentLine >= 0 && maxRight > minLeft && maxBottom > minTop) {
      result.add(
        Rect(
          left = minLeft,
          top = minTop - scrollY,
          right = maxRight,
          bottom = maxBottom - scrollY,
        )
      )
    }
    minLeft = Float.POSITIVE_INFINITY
    minTop = Float.POSITIVE_INFINITY
    maxRight = Float.NEGATIVE_INFINITY
    maxBottom = Float.NEGATIVE_INFINITY
  }

  for (offset in safeStart until safeEnd) {
    val ch = text[offset]
    if (ch == '\n' || ch == '\r') continue
    val line = runCatching { layout.getLineForOffset(offset) }.getOrNull() ?: continue
    if (line != currentLine) {
      flushLine()
      currentLine = line
    }
    val box = runCatching { layout.getBoundingBox(offset) }.getOrNull() ?: continue
    if (box.width > 0f && box.height > 0f) {
      minLeft = min(minLeft, box.left)
      minTop = min(minTop, box.top)
      maxRight = max(maxRight, box.right)
      maxBottom = max(maxBottom, box.bottom)
    }
  }
  flushLine()

  // Fallback for clusters whose trailing marks report zero bounding-box width on a single line.
  if (result.isEmpty() && safeStart < safeEnd) {
    runCatching {
      val line = layout.getLineForOffset(safeStart)
      val x1 = layout.getHorizontalPosition(safeStart, usePrimaryDirection = true)
      val x2 = layout.getHorizontalPosition(safeEnd, usePrimaryDirection = true)
      val left = min(x1, x2)
      val right = max(x1, x2)
      if (right > left) {
        result.add(
          Rect(
            left = left,
            top = layout.getLineTop(line) - scrollY,
            right = right,
            bottom = layout.getLineBottom(line) - scrollY,
          )
        )
      }
    }
  }
  return result
}
