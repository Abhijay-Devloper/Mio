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
  val chatAtBottomThreshold = 24.dp
  val scrollToBottomButtonSize = 44.dp
  val scrollToBottomIconSize = 24.dp
  val scrollToBottomBadgeMinSize = 18.dp
  val scrollToBottomBadgeHorizontalPad = 5.dp
  val messageItemGap = 6.dp
  val voiceDockClearance = 104.dp
  val voiceCircleActionSize = 52.dp
  val voicePillHeight = 46.dp
  val voicePillActiveHeight = 48.dp
  val voicePillIdleWidth = 82.dp
  val voicePillHoldWidth = 176.dp
  val voicePillLockedWidth = 204.dp
  val voiceSwipeDownCancelDp = 56.dp
  val hairline = 1.dp
  val badgeBorder = 1.5.dp
}

object MioRadii {
  val sm = 10.dp
  val md = 16.dp
  val lg = 22.dp
  val bubble = 20.dp
  val bubbleGrouped = 6.dp
  val wallpaperCardBottom = 32.dp
  val headerPill = 24.dp
  val profileCard = 24.dp
  val pill = 999.dp
}

object MioMotion {
  const val fastMs = 200
  const val standardMs = 280
  const val slowMs = 380
  const val typingCharFadeMs = 200
  const val waterDropMorphMs = 350
  const val sealRevealMs = 700
  const val voiceStateCrossfadeMs = 220
  const val voiceBlurTransitionMs = 200
  const val voiceBlurRadiusDp = 6f
  const val voiceBarPulseMs = 460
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

  // Backdrop blur (crystal-clear glass) & Snell-refraction optical parameters (zero chromatic color fringing)
  const val barBackdropBlurDp = 3.5f
  const val barSaturation = 1.30f
  const val barBezelDp = 16f
  const val barRefractionDp = 8f
  const val barDispersionDp = 0f

  const val lensRestBlurDp = 0.6f
  const val lensActiveBlurDp = 0f
  const val lensSaturation = 1.40f
  const val lensBezelDp = 20f
  const val tirActiveDispersionDp = 0f
  const val tirRestDispersionDp = 0f
  const val meniscusRefractionDp = 14f
  const val tabsBezelDp = 14f
  const val tabsRimRefractionDp = 4.5f
  const val tabsRimDispersionDp = 0f

  const val recorderRestMag = 1.12f
  const val recorderActiveMag = 1.16f
  const val recorderRestRefractionDp = 10f
  const val recorderActiveRefractionDp = 14f
}

