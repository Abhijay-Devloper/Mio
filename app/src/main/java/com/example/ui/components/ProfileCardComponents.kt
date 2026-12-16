package com.example.ui.components

import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.ui.theme.MioColors
import java.io.File

/**
 * Renders the top/upper-middle card background/banner image of the Profile Card
 * with a progressive bottom blur that melts smoothly into [MioColors.CardSurface]
 * behind the profile details.
 */
@Composable
fun ProfileCardBannerBackground(
  localBannerPath: String?,
  remoteBannerUrl: String,
  contentDescription: String?,
  modifier: Modifier = Modifier,
  bannerHeight: Dp = 250.dp,
) {
  val bannerBitmap = rememberSampledLocalBitmap(
    filePath = localBannerPath,
    maxEdgePx = 1600,
  )

  val hasImage = bannerBitmap != null || remoteBannerUrl.isNotBlank()

  Box(
    modifier = modifier
      .fillMaxWidth()
      .height(bannerHeight),
  ) {
    if (hasImage) {
      // Bottom layer: soft Gaussian-blurred banner visible across the lower fade zone
      val blurModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Modifier
          .fillMaxSize()
          .blur(radius = 22.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle)
      } else {
        Modifier.fillMaxSize()
      }

      if (bannerBitmap != null) {
        Image(
          bitmap = bannerBitmap.asImageBitmap(),
          contentDescription = null,
          contentScale = ContentScale.Crop,
          modifier = blurModifier,
        )
      } else {
        AsyncImage(
          model = remoteBannerUrl,
          contentDescription = null,
          contentScale = ContentScale.Crop,
          modifier = blurModifier,
        )
      }

      // Top layer: crisp original banner masked cleanly into the blurred layer below
      val sharpRevealModifier = Modifier
        .fillMaxSize()
        .graphicsLayer {
          compositingStrategy = CompositingStrategy.Offscreen
        }
        .drawWithContent {
          drawContent()
          drawRect(
            brush = Brush.verticalGradient(
              colorStops = arrayOf(
                0.0f to Color.Black,
                0.46f to Color.Black,
                0.76f to Color.Transparent,
                1.0f to Color.Transparent,
              )
            ),
            blendMode = BlendMode.DstIn,
          )
        }

      if (bannerBitmap != null) {
        Image(
          bitmap = bannerBitmap.asImageBitmap(),
          contentDescription = contentDescription,
          contentScale = ContentScale.Crop,
          modifier = sharpRevealModifier,
        )
      } else {
        AsyncImage(
          model = remoteBannerUrl,
          contentDescription = contentDescription,
          contentScale = ContentScale.Crop,
          modifier = sharpRevealModifier,
        )
      }
    } else {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(
            Brush.verticalGradient(
              colors = listOf(
                MioColors.GlassSurfaceElevated,
                MioColors.CardSurface,
              )
            )
          ),
      )
    }

    // Smooth vertical gradient fade into the dark card surface toward the lower half
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(
          Brush.verticalGradient(
            colorStops = arrayOf(
              0.0f to MioColors.PureBlack.copy(alpha = 0.06f),
              0.50f to Color.Transparent,
              0.72f to MioColors.CardSurface.copy(alpha = 0.38f),
              0.88f to MioColors.CardSurface.copy(alpha = 0.86f),
              1.0f to MioColors.CardSurface,
            )
          )
        ),
    )
  }
}

/**
 * Borderless circular profile avatar positioned inside the upper-middle left area
 * of the Profile Card.
 */
@Composable
fun ProfileCardCircularAvatar(
  localAvatarPath: String?,
  remoteAvatarUrl: String,
  contentDescription: String,
  modifier: Modifier = Modifier,
  size: Dp = 96.dp,
  onClick: (() -> Unit)? = null,
) {
  val avatarBitmap = rememberSampledLocalBitmap(
    filePath = localAvatarPath,
    maxEdgePx = 512,
  )

  val baseModifier = modifier
    .size(size)
    .clip(CircleShape)
    .background(MioColors.GlassSurfaceElevated)
  val interactiveModifier = if (onClick != null) {
    baseModifier.clickable(onClick = onClick)
  } else {
    baseModifier
  }

  Box(
    modifier = interactiveModifier,
    contentAlignment = Alignment.Center,
  ) {
    if (avatarBitmap != null) {
      Image(
        bitmap = avatarBitmap.asImageBitmap(),
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
    } else if (remoteAvatarUrl.isNotBlank()) {
      var imageLoaded by remember(remoteAvatarUrl) { mutableStateOf(false) }
      if (!imageLoaded) {
        Icon(
          imageVector = Icons.Outlined.Person,
          contentDescription = null,
          tint = MioColors.MutedText,
          modifier = Modifier.size(size * 0.44f),
        )
      }
      AsyncImage(
        model = remoteAvatarUrl,
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        onSuccess = { imageLoaded = true },
        onError = { imageLoaded = false },
        modifier = Modifier.fillMaxSize(),
      )
    } else {
      Icon(
        imageVector = Icons.Outlined.Person,
        contentDescription = contentDescription,
        tint = MioColors.MutedText,
        modifier = Modifier.size(size * 0.44f),
      )
    }
  }
}
