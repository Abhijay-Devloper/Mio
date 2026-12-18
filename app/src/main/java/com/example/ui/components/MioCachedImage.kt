package com.example.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import coil.request.CachePolicy
import coil.request.ImageRequest

/**
 * Builds a memoized Coil [ImageRequest] bounded to a fixed pixel size for avatars and thumbnails
 * so Coil hits memory/disk cache cleanly offline and avoids re-decoding bitmaps on tab swipes.
 */
@Composable
fun rememberCachedAvatarRequest(
  url: String,
  sizeDp: Dp,
  crossfade: Boolean = false,
): ImageRequest {
  val context = LocalContext.current
  val density = LocalDensity.current
  val sizePx = with(density) { sizeDp.roundToPx() }.coerceAtLeast(1)
  return remember(context, url, sizePx, crossfade) {
    ImageRequest.Builder(context)
      .data(url)
      .size(sizePx)
      .memoryCacheKey("avatar_${url}_$sizePx")
      .diskCacheKey("avatar_${url}_$sizePx")
      .memoryCachePolicy(CachePolicy.ENABLED)
      .diskCachePolicy(CachePolicy.ENABLED)
      .networkCachePolicy(CachePolicy.ENABLED)
      .crossfade(crossfade)
      .build()
  }
}

@Composable
fun rememberCachedThumbnailRequest(
  url: String,
  widthDp: Dp,
  heightDp: Dp,
  crossfade: Boolean = false,
): ImageRequest {
  val context = LocalContext.current
  val density = LocalDensity.current
  val widthPx = with(density) { widthDp.roundToPx() }.coerceAtLeast(1)
  val heightPx = with(density) { heightDp.roundToPx() }.coerceAtLeast(1)
  return remember(context, url, widthPx, heightPx, crossfade) {
    ImageRequest.Builder(context)
      .data(url)
      .size(widthPx, heightPx)
      .memoryCacheKey("thumb_${url}_${widthPx}x$heightPx")
      .diskCacheKey("thumb_${url}_${widthPx}x$heightPx")
      .memoryCachePolicy(CachePolicy.ENABLED)
      .diskCachePolicy(CachePolicy.ENABLED)
      .networkCachePolicy(CachePolicy.ENABLED)
      .crossfade(crossfade)
      .build()
  }
}

@Composable
fun rememberCachedMediaRequest(
  url: String,
  maxEdgePx: Int = 1440,
): ImageRequest {
  val context = LocalContext.current
  val bounded = maxEdgePx.coerceAtLeast(64)
  return remember(context, url, bounded) {
    ImageRequest.Builder(context)
      .data(url)
      .size(bounded)
      .memoryCachePolicy(CachePolicy.ENABLED)
      .diskCachePolicy(CachePolicy.ENABLED)
      .networkCachePolicy(CachePolicy.ENABLED)
      .crossfade(false)
      .build()
  }
}
