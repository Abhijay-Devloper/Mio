package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import com.example.core.media.WebpImageCompressor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Decodes local image files off the main thread with inSampleSize, EXIF correction,
 * and max-edge scaling so oversized camera files never cause OOM or HWUI texture crashes.
 */
@Composable
fun rememberSampledLocalBitmap(
  filePath: String?,
  maxEdgePx: Int,
): Bitmap? {
  val bitmapState = produceState<Bitmap?>(
    initialValue = null,
    key1 = filePath,
    key2 = maxEdgePx,
  ) {
    value = if (filePath.isNullOrBlank()) {
      null
    } else {
      withContext(Dispatchers.IO) {
        WebpImageCompressor.decodeSampledFile(filePath, maxEdgePx)
      }
    }
  }
  return bitmapState.value
}
