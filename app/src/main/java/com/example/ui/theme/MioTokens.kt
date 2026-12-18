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
  val typingBubbleWidth = 64.dp
  val typingBubbleHeight = 35.dp
  val typingBubbleTailOffset = 10.dp
  val typingBubbleTotalWidth = 74.dp
  val typingBubbleTotalHeight = 44.dp
  val typingDotDiameter = 7.dp
  val typingDotCenterStep = 13.dp
  val typingDotBounceDp = 2.2.dp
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
  val contextMenu = 28.dp
  val contextMenuSecondary = 24.dp
  val pill = 999.dp
}

object MioMotion {
  const val fastMs = 200
  const val standardMs = 280
  const val slowMs = 380
  const val typingCharFadeMs = 200
  const val typingBubbleEnterMs = 220
  const val typingDotCycleMs = 1100
  const val waterDropMorphMs = 350
  const val sealRevealMs = 700
  const val voiceStateCrossfadeMs = 220
  const val voiceBlurTransitionMs = 200
  const val voiceBlurRadiusDp = 6f
  const val voiceBarPulseMs = 460
  const val overlayEnterMs = 175
  const val overlayExitMs = 125
  const val overlayInitialScale = 0.86f
  const val overlayExitScale = 0.90f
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
  const val searchBarFocusMaxMag = 1.045f
  const val searchLensMaxMag = 1.26f
  const val navLensRestMag = 1.0f
  const val navLensMaxMag = 1.20f
  const val navBackdropMaxMag = 1.24f
  const val pillRowPressScale = 0.985f

  // Area-preserving droplet stretch/squash bounds during rapid slides
  const val maxStretchFraction = 0.085f
  const val squashCoupling = 0.36f
  const val velocityReferencePx = 2400f

  // Backdrop blur (crystal-clear glass) & Snell-refraction optical parameters (zero chromatic color fringing)
  const val barBackdropBlurDp = 3.2f
  const val barSaturation = 1.42f
  const val barBezelDp = 22f
  const val barRefractionDp = 13f
  const val barDispersionDp = 0f

  const val lensRestBlurDp = 0.5f
  const val lensActiveBlurDp = 0f
  const val lensSaturation = 1.52f
  const val lensBezelDp = 24f
  const val tirActiveDispersionDp = 0f
  const val tirRestDispersionDp = 0f
  const val meniscusRefractionDp = 22f
  const val tabsBezelDp = 17f
  const val tabsRimRefractionDp = 7.5f
  const val tabsRimDispersionDp = 0f

  const val recorderRestMag = 1.17f
  const val recorderActiveMag = 1.23f
  const val recorderRestRefractionDp = 15f
  const val recorderActiveRefractionDp = 21f

  // Floating Context Menu Liquid Glass optical refraction & backdrop magnification
  const val contextMenuCornerRadiusDp = 28f
  const val contextMenuBackdropBlurDp = 1.6f
  const val contextMenuBezelDp = 28f
  const val contextMenuRefractionDp = 24f
  const val contextMenuMagnification = 1.14f
  const val contextMenuSaturation = 1.44f
  const val contextMenuWidthDp = 248f
  const val contextMenuScreenMarginDp = 16f
  const val contextMenuAnchorGapDp = 10f
  const val contextMenuDragHandleHeightDp = 28f
  const val contextMenuDragDotSizeDp = 4f
  const val contextMenuDragDotGapDp = 5f

  // Floating Chat List Option Tray & Duration Sub-Tray
  const val chatOptionMenuWidthDp = 242f
  const val chatOptionDurationTrayWidthDp = 166f
  const val chatOptionDurationOverlapDp = 26f
  const val chatOptionDurationBottomOffsetDp = 18f

  // Double-tap Liquid Glass Reaction Pill & Expanded Emoji Tray
  const val reactionPillHeightDp = 54f
  const val reactionPillHorizontalPadDp = 12f
  const val reactionTrayWidthDp = 316f
  const val reactionTrayHeightDp = 342f
  const val reactionTrayGridColumns = 6
  const val reactionTrayGapDp = 10f
}

