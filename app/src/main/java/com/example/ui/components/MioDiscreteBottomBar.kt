package com.example.ui.components

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.MioColors
import com.example.ui.theme.MioLiquidPhysics
import com.example.ui.theme.MioRadii
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

enum class MioDiscreteTab(
  val route: String,
  val label: String,
  val iconRes: Int,
  val activeColor: Color,
  val activeTintGlow: Color,
) {
  CHAT(
    route = "chats",
    label = "Chat",
    iconRes = R.drawable.ic_nav_chats,
    activeColor = MioColors.NavChatBlue,
    activeTintGlow = MioColors.GlassCausticCool,
  ),
  SEARCH(
    route = "search",
    label = "Search",
    iconRes = R.drawable.ic_nav_search,
    activeColor = MioColors.PrimaryText,
    activeTintGlow = MioColors.GlassCausticRose,
  ),
  CALLS(
    route = "calls",
    label = "Calls",
    iconRes = R.drawable.ic_nav_calls,
    activeColor = MioColors.CallIconGreen,
    activeTintGlow = MioColors.CallIconGreen.copy(alpha = 0.28f),
  ),
  PROFILE(
    route = "settings",
    label = "Profile",
    iconRes = R.drawable.ic_nav_profile,
    activeColor = MioColors.RoseAccent,
    activeTintGlow = MioColors.GlassCausticRose,
  ),
}

@Composable
fun MioDiscreteBottomBar(
  currentRoute: String?,
  chatBadgeCount: Int,
  onTabSelected: (MioDiscreteTab) -> Unit,
  modifier: Modifier = Modifier,
  backdropLayer: GraphicsLayer? = null,
  backdropOriginInRoot: Offset = Offset.Zero,
) {
  val tabs = MioDiscreteTab.entries
  val selectedIndex = remember(currentRoute) {
    when (currentRoute) {
      MioDiscreteTab.CHAT.route -> 0
      MioDiscreteTab.SEARCH.route -> 1
      MioDiscreteTab.CALLS.route -> 2
      MioDiscreteTab.PROFILE.route -> 3
      else -> 0
    }
  }

  val density = LocalDensity.current
  val haptic = LocalHapticFeedback.current
  val scope = rememberCoroutineScope()
  val currentOnTabSelected by rememberUpdatedState(onTabSelected)
  val currentSelectedIndex by rememberUpdatedState(selectedIndex)

  val tabsLayer = rememberGraphicsLayer()

  var barSize by remember { mutableStateOf(IntSize.Zero) }
  var barOriginInRoot by remember { mutableStateOf(Offset.Zero) }
  var trackSize by remember { mutableStateOf(IntSize.Zero) }
  var trackOriginInRoot by remember { mutableStateOf(Offset.Zero) }

  var isDragging by remember { mutableStateOf(false) }
  var isPressed by remember { mutableStateOf(false) }
  var dragVelocityX by remember { mutableFloatStateOf(0f) }
  var lastHapticSlot by remember { mutableIntStateOf(selectedIndex) }

  val tabCount = tabs.size
  val trackWidthPx = trackSize.width.toFloat()
  val trackHeightPx = trackSize.height.toFloat()
  val slotWidthPx = if (trackWidthPx > 0f) trackWidthPx / tabCount else 0f

  val lensCenterXAnim = remember { Animatable(0f) }
  val transitionPulseAnim = remember { Animatable(0f) }

  LaunchedEffect(selectedIndex, slotWidthPx, isDragging) {
    if (slotWidthPx <= 0f || isDragging) return@LaunchedEffect
    val targetCenter = (selectedIndex + 0.5f) * slotWidthPx
    if (lensCenterXAnim.value <= 0f) {
      lensCenterXAnim.snapTo(targetCenter)
    } else {
      val travelDistance = abs(targetCenter - lensCenterXAnim.value)
      if (travelDistance > 4f) {
        scope.launch {
          transitionPulseAnim.snapTo((travelDistance / (slotWidthPx * 2f)).coerceIn(0.55f, 1f))
          transitionPulseAnim.animateTo(
            targetValue = 0f,
            animationSpec = spring(
              dampingRatio = 0.68f,
              stiffness = 300f,
            ),
          )
        }
      }
      lensCenterXAnim.animateTo(
        targetValue = targetCenter,
        animationSpec = spring(
          dampingRatio = MioLiquidPhysics.lensTranslateDamping,
          stiffness = MioLiquidPhysics.lensTranslateStiffness,
        ),
      )
    }
  }

  val interactionLift by animateFloatAsState(
    targetValue = when {
      isDragging -> 1f
      isPressed -> 0.90f
      else -> 0f
    },
    animationSpec = spring(
      dampingRatio = MioLiquidPhysics.lensMagDamping,
      stiffness = MioLiquidPhysics.lensMagStiffness,
    ),
    label = "NavLensInteractionLift",
  )

  val activeVelocityX = if (isDragging) {
    dragVelocityX
  } else {
    lensCenterXAnim.velocity
  }
  val rawStretch = (activeVelocityX / MioLiquidPhysics.velocityReferencePx)
    .coerceIn(-1f, 1f) * MioLiquidPhysics.maxStretchFraction
  val stretchFactor by animateFloatAsState(
    targetValue = rawStretch,
    animationSpec = spring(
      dampingRatio = 0.68f,
      stiffness = 460f,
    ),
    label = "NavLensStretch",
  )

  val activeSignal = maxOf(interactionLift, transitionPulseAnim.value.coerceIn(0f, 1f))

  // Sleek, subtle swell when active so the lens stays centered on the bar rather than jumping above it
  val lensShellScale = (1.0f + 0.020f * activeSignal).coerceIn(1.0f, 1.03f)
  val lensContentMagnification = (
    1.0f +
      (MioLiquidPhysics.navLensMaxMag - 1.0f) * activeSignal
    ).coerceIn(MioLiquidPhysics.minMagnification, MioLiquidPhysics.navLensMaxMag)
  val backdropMagnification = (
    1.0f +
      (MioLiquidPhysics.navBackdropMaxMag - 1.0f) * activeSignal
    ).coerceIn(MioLiquidPhysics.minMagnification, MioLiquidPhysics.navBackdropMaxMag)

  val hoveredIndex = if (slotWidthPx > 0f && lensCenterXAnim.value > 0f) {
    (lensCenterXAnim.value / slotWidthPx).toInt().coerceIn(0, tabCount - 1)
  } else {
    selectedIndex
  }
  val activeTab = tabs[hoveredIndex]

  val capsuleShape = RoundedCornerShape(MioRadii.pill)
  val barHeight = 66.dp
  val trackHorizontalPadding = 5.dp
  val trackVerticalPadding = 5.dp

  Box(
    modifier = modifier
      .fillMaxWidth()
      .navigationBarsPadding()
      .padding(horizontal = 18.dp, vertical = 10.dp),
    contentAlignment = Alignment.Center,
  ) {
    Box(
      modifier = Modifier
        .widthIn(max = 460.dp)
        .fillMaxWidth()
        .height(barHeight)
        .onGloballyPositioned { coords ->
          barSize = coords.size
          barOriginInRoot = coords.positionInRoot()
        },
    ) {
      // 1) Live-Refracting Liquid Glass Capsule Bar Backdrop
      Box(
        modifier = Modifier
          .matchParentSize()
          .shadow(
            elevation = 20.dp,
            shape = capsuleShape,
            ambientColor = Color.Black.copy(alpha = 0.68f),
            spotColor = activeTab.activeColor.copy(alpha = 0.22f),
          )
          .clip(capsuleShape),
      ) {
        if (backdropLayer != null && barSize.width > 0 && barSize.height > 0) {
          val barOffsetX = barOriginInRoot.x - backdropOriginInRoot.x
          val barOffsetY = barOriginInRoot.y - backdropOriginInRoot.y
          Canvas(
            modifier = Modifier
              .fillMaxSize()
              .liquidGlassLensShader(
                sizePx = barSize,
                focalX = 0.5f,
                focalY = 0.5f,
                magnification = 1.0f,
                bezelDp = MioLiquidPhysics.barBezelDp.dp,
                refractionDp = MioLiquidPhysics.barRefractionDp.dp,
                dispersionDp = MioLiquidPhysics.barDispersionDp.dp,
                tirGlow = 0.22f,
                saturation = MioLiquidPhysics.barSaturation,
                verticalRefractScale = 1f,
                enabled = true,
              )
              .liquidGlassBackdropBlur(MioLiquidPhysics.barBackdropBlurDp.dp),
          ) {
            drawRect(MioColors.PureBlack)
            translate(left = -barOffsetX, top = -barOffsetY) {
              drawLayer(backdropLayer)
            }
          }
        }

        // Light translucent glass surface tint + crisp specular rim
        Box(
          modifier = Modifier
            .fillMaxSize()
            .background(
              if (backdropLayer != null) {
                Brush.verticalGradient(
                  colors = listOf(
                    MioColors.GlassBarFill,
                    MioColors.GlassBarDeep,
                  )
                )
              } else {
                Brush.verticalGradient(
                  colors = listOf(
                    MioColors.GlassBarFallbackFill,
                    MioColors.GlassBarFallbackFill,
                  )
                )
              }
            )
            .drawBehind {
              val corner = CornerRadius(size.height / 2f, size.height / 2f)
              drawRoundRect(
                brush = Brush.verticalGradient(
                  colors = listOf(
                    Color.White.copy(alpha = 0.10f),
                    Color.Transparent,
                  ),
                  startY = 0f,
                  endY = size.height * 0.34f,
                ),
                cornerRadius = corner,
              )
            }
            .border(
              width = 1.dp,
              brush = Brush.linearGradient(
                colors = listOf(
                  MioColors.GlassRimBright,
                  MioColors.GlassRimMid,
                  MioColors.GlassRimSubtle,
                ),
                start = Offset.Zero,
                end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
              ),
              shape = capsuleShape,
            ),
        )
      }

      // 2) Interactive Track (Single-Source Tab Icons + Unified Clear/TIR Liquid Glass Lens)
      Box(
        modifier = Modifier
          .fillMaxSize()
          .padding(horizontal = trackHorizontalPadding, vertical = trackVerticalPadding)
          .onGloballyPositioned { coords ->
            trackSize = coords.size
            trackOriginInRoot = coords.positionInRoot()
          }
          .pointerInput(tabCount) {
            awaitEachGesture {
              val down = awaitFirstDown(requireUnconsumed = false)
              isPressed = true
              lastHapticSlot = currentSelectedIndex

              var lastTimeMs = down.uptimeMillis

              val dragStart = awaitHorizontalTouchSlopOrCancellation(down.id) { change, overSlop ->
                isDragging = true
                change.consume()
                val w = size.width.toFloat().coerceAtLeast(1f)
                val sw = w / tabCount
                val nextCenter = change.position.x.coerceIn(sw * 0.5f, w - sw * 0.5f)
                scope.launch { lensCenterXAnim.snapTo(nextCenter) }
                dragVelocityX = (overSlop * 45f).coerceIn(
                  -MioLiquidPhysics.velocityReferencePx,
                  MioLiquidPhysics.velocityReferencePx,
                )
              }

              if (dragStart != null) {
                horizontalDrag(dragStart.id) { change ->
                  val w = size.width.toFloat().coerceAtLeast(1f)
                  val sw = w / tabCount
                  val dx = change.positionChange().x
                  val dtSec = ((change.uptimeMillis - lastTimeMs).coerceAtLeast(4L)) / 1000f
                  dragVelocityX = (dx / dtSec).coerceIn(
                    -MioLiquidPhysics.velocityReferencePx,
                    MioLiquidPhysics.velocityReferencePx,
                  )
                  lastTimeMs = change.uptimeMillis
                  change.consume()

                  val clampedCenter = change.position.x.coerceIn(sw * 0.5f, w - sw * 0.5f)
                  val newSlot = (clampedCenter / sw).toInt().coerceIn(0, tabCount - 1)
                  if (newSlot != lastHapticSlot) {
                    lastHapticSlot = newSlot
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  }
                  scope.launch { lensCenterXAnim.snapTo(clampedCenter) }
                }
              }

              val w = size.width.toFloat().coerceAtLeast(1f)
              val sw = w / tabCount
              if (isDragging && sw > 0f) {
                val targetSlot = (lensCenterXAnim.value / sw).toInt().coerceIn(0, tabCount - 1)
                val targetTab = tabs[targetSlot]
                val targetCenter = (targetSlot + 0.5f) * sw
                isDragging = false
                dragVelocityX = 0f
                isPressed = false
                if (targetSlot != currentSelectedIndex) {
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  currentOnTabSelected(targetTab)
                }
                scope.launch {
                  lensCenterXAnim.animateTo(
                    targetValue = targetCenter,
                    animationSpec = spring(
                      dampingRatio = MioLiquidPhysics.lensTranslateDamping,
                      stiffness = MioLiquidPhysics.lensTranslateStiffness,
                    ),
                  )
                }
              } else {
                isDragging = false
                dragVelocityX = 0f
                isPressed = false
              }
            }
          },
      ) {
        // Base Single-Source Tab Row recorded into tabsLayer (never duplicated!)
        Box(
          modifier = Modifier
            .fillMaxSize()
            .drawWithContent {
              tabsLayer.record {
                this@drawWithContent.drawContent()
              }
              drawLayer(tabsLayer)
            },
        ) {
          NavTabRowContent(
            tabs = tabs,
            selectedIndex = hoveredIndex,
            chatBadgeCount = chatBadgeCount,
            onTabClicked = { tab ->
              haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              scope.launch {
                transitionPulseAnim.snapTo(0.85f)
                transitionPulseAnim.animateTo(
                  targetValue = 0f,
                  animationSpec = spring(
                    dampingRatio = 0.68f,
                    stiffness = 300f,
                  ),
                )
              }
              onTabSelected(tab)
            },
          )
        }

        // Single Unified Liquid Glass Lens (centered vertically on the slider via Alignment.CenterStart + requiredSize;
        // backdrop receives 360° meniscus refraction while tabs receive horizontal-only rim refraction so zero top/bottom duplication)
        if (slotWidthPx > 0f && trackSize.height > 0 && lensCenterXAnim.value > 0f) {
          val lensWidthPx = slotWidthPx * (0.95f + 0.14f * activeSignal)
          val extraVerticalPx = with(density) { 5.dp.toPx() } * activeSignal
          val halfExtraVerticalPx = extraVerticalPx * 0.5f
          val lensHeightPx = trackHeightPx + extraVerticalPx

          val centerPx = lensCenterXAnim.value.coerceIn(slotWidthPx * 0.5f, trackWidthPx - slotWidthPx * 0.5f)
          val rawLeftPx = centerPx - lensWidthPx * 0.5f

          val lensWidthDp = with(density) { lensWidthPx.toDp() }
          val lensHeightDp = with(density) { lensHeightPx.toDp() }
          val lensSize = IntSize(
            lensWidthPx.roundToInt().coerceAtLeast(2),
            lensHeightPx.roundToInt().coerceAtLeast(2),
          )

          val lensBackdropBlurDp = (
            MioLiquidPhysics.lensRestBlurDp -
              (MioLiquidPhysics.lensRestBlurDp - MioLiquidPhysics.lensActiveBlurDp) * activeSignal
            ).coerceAtLeast(0f).dp

          val backdropRefractionDp = (MioLiquidPhysics.meniscusRefractionDp * activeSignal).dp
          val backdropDispersionDp = (MioLiquidPhysics.tirActiveDispersionDp * activeSignal).dp
          val tabsRefractionDp = (MioLiquidPhysics.tabsRimRefractionDp * activeSignal).dp
          val tabsDispersionDp = (MioLiquidPhysics.tabsRimDispersionDp * activeSignal).dp
          val lensTirGlow = activeSignal.coerceIn(0f, 1f)

          Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.CenterStart,
          ) {
            Box(
              modifier = Modifier
                .offset { IntOffset(rawLeftPx.roundToInt(), 0) }
                .requiredSize(lensWidthDp, lensHeightDp)
                .graphicsLayer {
                  scaleX = lensShellScale * (1f + abs(stretchFactor) * 0.7f)
                  scaleY = lensShellScale * (1f - abs(stretchFactor) * MioLiquidPhysics.squashCoupling * 0.7f)
                  transformOrigin = TransformOrigin.Center
                }
                .shadow(
                  elevation = 8.dp * activeSignal,
                  shape = capsuleShape,
                  ambientColor = Color.Black.copy(alpha = 0.55f),
                  spotColor = activeTab.activeColor.copy(alpha = 0.25f),
                )
                .clip(capsuleShape)
                .drawWithContent {
                  drawContent()
                  drawLiquidGlassDropletRim(
                    accentColor = activeTab.activeColor,
                    activeGlow = activeSignal,
                  )
                },
            ) {
              // 1) Backdrop artwork layer: gets full 360° glass meniscus refraction & TIR rainbow when active
              if (backdropLayer != null) {
                val lensBackdropX = (trackOriginInRoot.x - backdropOriginInRoot.x) + rawLeftPx
                val lensBackdropY = (trackOriginInRoot.y - backdropOriginInRoot.y) - halfExtraVerticalPx
                Canvas(
                  modifier = Modifier
                    .fillMaxSize()
                    .liquidGlassLensShader(
                      sizePx = lensSize,
                      focalX = 0.5f + stretchFactor * 0.45f,
                      focalY = 0.5f,
                      magnification = backdropMagnification,
                      bezelDp = MioLiquidPhysics.lensBezelDp.dp,
                      refractionDp = backdropRefractionDp,
                      dispersionDp = backdropDispersionDp,
                      stretch = stretchFactor,
                      tirGlow = lensTirGlow,
                      saturation = MioLiquidPhysics.lensSaturation,
                      verticalRefractScale = 1f,
                      enabled = activeSignal > 0.03f,
                    )
                    .liquidGlassBackdropBlur(lensBackdropBlurDp),
                ) {
                  drawRect(MioColors.PureBlack)
                  translate(left = -lensBackdropX, top = -lensBackdropY) {
                    drawLayer(backdropLayer)
                  }
                }
              } else {
                Box(
                  modifier = Modifier
                    .fillMaxSize()
                    .background(MioColors.PureBlack),
                )
              }

              // 2) Clean translucent glass luminosity wash (frosted pill at rest -> crystal-clear when sliding)
              Box(
                modifier = Modifier
                  .fillMaxSize()
                  .background(
                    Brush.verticalGradient(
                      colors = listOf(
                        Color.White.copy(alpha = 0.11f - 0.03f * activeSignal),
                        Color.White.copy(alpha = 0.04f - 0.02f * activeSignal),
                      )
                    )
                  ),
              )

              // 3) Single-source tabsLayer aligned 1:1 with the centered lens window
              //    (verticalRefractScale = 0f guarantees zero top/bottom icon or label duplication)
              Canvas(
                modifier = Modifier
                  .fillMaxSize()
                  .liquidGlassLensShader(
                    sizePx = lensSize,
                    focalX = 0.5f + stretchFactor * 0.45f,
                    focalY = 0.5f,
                    magnification = lensContentMagnification,
                    bezelDp = MioLiquidPhysics.tabsBezelDp.dp,
                    refractionDp = tabsRefractionDp,
                    dispersionDp = tabsDispersionDp,
                    stretch = stretchFactor,
                    tirGlow = 0f,
                    saturation = 1f,
                    verticalRefractScale = 0f,
                    enabled = activeSignal > 0.03f,
                  ),
              ) {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && lensContentMagnification > 1.001f) {
                  scale(
                    scale = lensContentMagnification,
                    pivot = Offset(size.width * 0.5f, size.height * 0.5f),
                  ) {
                    translate(left = -rawLeftPx, top = halfExtraVerticalPx) {
                      drawLayer(tabsLayer)
                    }
                  }
                } else {
                  translate(left = -rawLeftPx, top = halfExtraVerticalPx) {
                    drawLayer(tabsLayer)
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun NavTabRowContent(
  tabs: List<MioDiscreteTab>,
  selectedIndex: Int,
  chatBadgeCount: Int,
  onTabClicked: (MioDiscreteTab) -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxSize(),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    tabs.forEachIndexed { index, tab ->
      val isSelected = index == selectedIndex
      val tintColor by animateColorAsState(
        targetValue = if (isSelected) tab.activeColor else Color.White.copy(alpha = 0.88f),
        animationSpec = spring(
          dampingRatio = MioLiquidPhysics.lensMagDamping,
          stiffness = MioLiquidPhysics.lensMagStiffness,
        ),
        label = "NavTabTint_${tab.route}",
      )

      val interaction = remember { MutableInteractionSource() }
      Column(
        modifier = Modifier
          .weight(1f)
          .fillMaxHeight()
          .clip(RoundedCornerShape(MioRadii.pill))
          .clickable(
            interactionSource = interaction,
            indication = null,
            role = Role.Tab,
            onClick = { onTabClicked(tab) },
          )
          .testTag("nav_${tab.route}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
      ) {
        if (tab == MioDiscreteTab.CHAT && chatBadgeCount > 0) {
          BadgedBox(
            badge = {
              Badge(
                containerColor = MioColors.RoseAccent,
                contentColor = MioColors.PureBlack,
              ) {
                Text(
                  text = if (chatBadgeCount > 99) "99+" else chatBadgeCount.toString(),
                  fontSize = 10.sp,
                  fontWeight = FontWeight.Bold,
                )
              }
            },
          ) {
            Icon(
              painter = painterResource(id = tab.iconRes),
              contentDescription = tab.label,
              tint = tintColor,
              modifier = Modifier.size(20.dp),
            )
          }
        } else {
          Icon(
            painter = painterResource(id = tab.iconRes),
            contentDescription = tab.label,
            tint = tintColor,
            modifier = Modifier.size(20.dp),
          )
        }
        Text(
          text = tab.label,
          color = tintColor,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          style = MaterialTheme.typography.labelSmall.copy(
            fontSize = 10.5.sp,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
          ),
        )
      }
    }
  }
}
