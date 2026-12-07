package com.example.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp

object MioSpacing {
  val xxs = 4.dp
  val xs = 8.dp
  val sm = 12.dp
  val md = 16.dp
  val lg = 24.dp
  val xl = 32.dp
  val xxl = 48.dp
  val wallpaperHeaderTopOffset = 145.dp
  val minTouchTarget = 48.dp
}

object MioRadii {
  val sm = 10.dp
  val md = 16.dp
  val lg = 22.dp
  val bubble = 20.dp
  val bubbleGrouped = 6.dp
  val wallpaperCardBottom = 32.dp
  val headerPill = 24.dp
  val pill = 999.dp
}

object MioMotion {
  const val fastMs = 200
  const val standardMs = 280
  const val slowMs = 380
  const val sealRevealMs = 700
}

object MioGradients {
  // Soft blush (#FE8492) to crimson (#A42527) on my bubbles
  val myBubble = Brush.linearGradient(
    colors = listOf(
      MioColors.BlushCrimsonSoft,
      MioColors.CrimsonPrimary,
    )
  )

  // Soft blush (#FE8492) to crimson (#A42527) on the send button
  val sendButton = Brush.linearGradient(
    colors = listOf(
      MioColors.BlushRose,
      MioColors.CrimsonPrimary,
    )
  )

  // Vertical sunset gradient permitted for Sign-In screen and MIP letter:
  // #221820 -> #A42527 -> #FE8492 -> #5196CE -> #262F45
  val sunsetVertical = Brush.verticalGradient(
    colors = listOf(
      MioColors.PlumBase,
      MioColors.CrimsonPrimary,
      MioColors.BlushRose,
      MioColors.TwilightBlue,
      MioColors.MidnightSlate,
    )
  )
}

object MioLiquidPhysics {
  // Damped spring parameters tuned for fluid yet controlled iOS-style lens motion
  const val lensTranslateStiffness = 400f
  const val lensTranslateDamping = 0.72f

  const val lensMagStiffness = 440f
  const val lensMagDamping = 0.70f

  const val lensPressStiffness = 520f
  const val lensPressDamping = 0.66f

  // Strictly clamped magnification bounds: visible optical lens effect without text clipping
  const val minMagnification = 1.0f
  const val searchBarFocusMaxMag = 1.035f
  const val searchLensMaxMag = 1.18f
  const val navLensRestMag = 1.0f
  const val navLensMaxMag = 1.14f
  const val navBackdropMaxMag = 1.16f
  const val pillRowPressScale = 0.985f

  // Area-preserving droplet stretch/squash bounds during rapid slides
  const val maxStretchFraction = 0.085f
  const val squashCoupling = 0.36f
  const val velocityReferencePx = 2400f

  // Backdrop blur (<= 4dp per LiquidLens spec) & Snell-refraction optical parameters
  const val barBackdropBlurDp = 4.0f
  const val barSaturation = 1.45f
  const val barBezelDp = 16f
  const val barRefractionDp = 8f
  const val barDispersionDp = 2.0f

  const val lensRestBlurDp = 2.0f
  const val lensActiveBlurDp = 0.4f
  const val lensSaturation = 1.65f
  const val lensBezelDp = 20f
  const val tirActiveDispersionDp = 5.5f
  const val tirRestDispersionDp = 0f
  const val meniscusRefractionDp = 14f
  const val tabsBezelDp = 14f
  const val tabsRimRefractionDp = 4.5f
  const val tabsRimDispersionDp = 3.8f
}

