package com.example.ui.components

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.MioColors
import com.example.ui.theme.MioLiquidPhysics
import com.example.ui.theme.MioRadii
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private const val LIQUID_GLASS_CAPSULE_AGSL_SHADER = """
  uniform shader composable;
  uniform float2 uResolution;
  uniform float2 uFocal;
  uniform float uMagnification;
  uniform float uBezelPx;
  uniform float uRefractionPx;
  uniform float uDispersionPx;
  uniform float uStretch;
  uniform float uTirGlow;
  uniform float uSaturation;
  uniform float uVerticalRefractScale;

  half4 main(float2 fragCoord) {
    float2 safeRes = max(uResolution, float2(2.0));
    float2 halfSize = safeRes * 0.5;
    float radius = max(min(halfSize.x, halfSize.y), 1.0);
    float2 boxHalf = max(halfSize - float2(radius), float2(0.0));

    // Exact signed distance to capsule/rounded rect (dist < 0 inside)
    float2 p = fragCoord - halfSize;
    float2 q = abs(p) - boxHalf;
    float dist = length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - radius;
    float depth = -dist;

    // Exact outward unit normal of capsule SDF
    float2 sgn = float2(p.x >= 0.0 ? 1.0 : -1.0, p.y >= 0.0 ? 1.0 : -1.0);
    float2 gradLocal = (q.x > 0.0 && q.y > 0.0)
      ? normalize(q)
      : (q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0));
    float2 normal = sgn * gradLocal;

    // LiquidLens Section 2: Convex squircle profile h(x) = (1 - (1-x)^4)^(1/4) + Snell's law (n=1.5)
    float bezel = clamp(uBezelPx, 2.0, radius);
    float inBezel = (dist < 0.0 && depth < bezel) ? 1.0 : 0.0;
    float x = clamp(depth / bezel, 0.001, 0.9999);
    float oneMinusX = clamp(1.0 - x, 0.0001, 0.9999);
    float h = pow(max(1.0 - pow(oneMinusX, 4.0), 0.0001), 0.25);
    float slope = pow(oneMinusX, 3.0) / max(pow(h, 3.0), 0.0001);
    float theta1 = atan(slope);
    float theta2 = asin(clamp(sin(theta1) / 1.5, -0.999, 0.999));
    float deflection = max(tan(theta1 - theta2), 0.0);
    // Max deflection for n=1.5 is sqrt(1.5^2 - 1) = 1.118034
    float bezelMag = inBezel * clamp(deflection / 1.118034, 0.0, 1.0);

    float mag = clamp(uMagnification, 1.0, 1.35);
    float2 focalPx = float2(
      clamp(uFocal.x, 0.15, 0.85) * safeRes.x,
      clamp(uFocal.y, 0.15, 0.85) * safeRes.y
    );
    float2 magCoord = focalPx + (fragCoord - focalPx) / mag;

    // Push sample coordinates OUTWARD along normal (magnifying lens; verticalRefractScale=0 keeps tabs free of top/bottom duplication)
    float vScale = clamp(uVerticalRefractScale, 0.0, 1.0);
    float2 refractDir = float2(normal.x, normal.y * vScale);
    float2 baseCoord = magCoord + refractDir * (bezelMag * uRefractionPx);
    baseCoord.x -= uStretch * (radius * 0.28) * bezelMag;

    // Chromatic TIR dispersion along curved bezel
    float endBoost = 0.45 + 0.55 * abs(normal.x);
    float2 dispVec = refractDir * (bezelMag * endBoost * uDispersionPx);

    float2 coordR = clamp(baseCoord + dispVec, float2(0.5), safeRes - float2(0.5));
    float2 coordG = clamp(baseCoord, float2(0.5), safeRes - float2(0.5));
    float2 coordB = clamp(baseCoord - dispVec, float2(0.5), safeRes - float2(0.5));

    half4 sR = composable.eval(coordR);
    half4 sG = composable.eval(coordG);
    half4 sB = composable.eval(coordB);

    // Maintain valid premultiplied alpha (rgb <= a)
    half outA = clamp(max(sG.a, max(sR.a, sB.a)), 0.0, 1.0);
    half3 rgb = half3(min(sR.r, outA), min(sG.g, outA), min(sB.b, outA));

    // Adaptive glass saturation boost (LiquidLens: saturate(1.4..1.8))
    if (abs(uSaturation - 1.0) > 0.01 && outA > 0.001) {
      half3 unpremul = rgb / outA;
      half luma = dot(unpremul, half3(0.2126, 0.7152, 0.0722));
      half3 satRgb = clamp(mix(half3(luma), unpremul, half(clamp(uSaturation, 0.8, 2.5))), half3(0.0), half3(1.0));
      rgb = satRgb * outA;
    }

    // Subtle spectral TIR rim caustic along the outer glass edge when active
    float rimGlow = inBezel * smoothstep(0.65, 0.0, x) * clamp(uTirGlow, 0.0, 1.0);
    float sideBalance = clamp(normal.x * 0.5 + 0.5, 0.0, 1.0);
    half3 coolTir = half3(0.22, 0.78, 1.0);
    half3 warmTir = half3(1.0, 0.48, 0.24);
    half3 tirColor = mix(coolTir, warmTir, half(sideBalance));
    rgb = min(half3(outA), rgb + tirColor * half(rimGlow * 0.22) * outA);

    return half4(rgb.r, rgb.g, rgb.b, outA);
  }
"""

@RequiresApi(Build.VERSION_CODES.S)
@Composable
fun rememberBackdropBlurEffect(radiusDp: Dp): androidx.compose.ui.graphics.RenderEffect? {
  val density = LocalDensity.current
  val radiusPx = with(density) { radiusDp.toPx() }.coerceAtLeast(0f)
  if (radiusPx < 0.5f) return null
  return remember(radiusPx) {
    runCatching {
      RenderEffect.createBlurEffect(radiusPx, radiusPx, Shader.TileMode.CLAMP).asComposeRenderEffect()
    }.getOrNull()
  }
}

@Composable
fun Modifier.liquidGlassBackdropBlur(radiusDp: Dp): Modifier {
  if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || radiusDp.value < 0.5f) return this
  val effect = rememberBackdropBlurEffect(radiusDp) ?: return this
  return this.graphicsLayer {
    renderEffect = effect
  }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun rememberLiquidGlassShaderEffect(
  widthPx: Float,
  heightPx: Float,
  focalX: Float,
  focalY: Float,
  magnification: Float,
  bezelPx: Float,
  refractionPx: Float,
  dispersionPx: Float,
  stretch: Float,
  tirGlow: Float,
  saturation: Float,
  verticalRefractScale: Float,
): androidx.compose.ui.graphics.RenderEffect? {
  val shader = remember {
    runCatching { RuntimeShader(LIQUID_GLASS_CAPSULE_AGSL_SHADER) }.getOrNull()
  } ?: return null

  if (widthPx <= 2f || heightPx <= 2f) return null

  return runCatching {
    shader.setFloatUniform("uResolution", widthPx, heightPx)
    shader.setFloatUniform("uFocal", focalX.coerceIn(0.15f, 0.85f), focalY.coerceIn(0.15f, 0.85f))
    shader.setFloatUniform("uMagnification", magnification.coerceIn(MioLiquidPhysics.minMagnification, 1.35f))
    shader.setFloatUniform("uBezelPx", bezelPx.coerceIn(2f, minOf(widthPx, heightPx) * 0.5f))
    shader.setFloatUniform("uRefractionPx", refractionPx.coerceIn(0f, 60f))
    shader.setFloatUniform("uDispersionPx", dispersionPx.coerceIn(0f, 32f))
    shader.setFloatUniform(
      "uStretch",
      stretch.coerceIn(-MioLiquidPhysics.maxStretchFraction, MioLiquidPhysics.maxStretchFraction),
    )
    shader.setFloatUniform("uTirGlow", tirGlow.coerceIn(0f, 1f))
    shader.setFloatUniform("uSaturation", saturation.coerceIn(0.8f, 2.5f))
    shader.setFloatUniform("uVerticalRefractScale", verticalRefractScale.coerceIn(0f, 1f))
    RenderEffect.createRuntimeShaderEffect(shader, "composable").asComposeRenderEffect()
  }.getOrNull()
}

/**
 * Applies API 33+ AGSL capsule-SDF convex squircle + Snell's law edge refraction,
 * lens magnification, saturation boost, and TIR chromatic dispersion.
 */
@Composable
fun Modifier.liquidGlassLensShader(
  sizePx: IntSize,
  focalX: Float = 0.5f,
  focalY: Float = 0.5f,
  magnification: Float,
  bezelDp: Dp = 18.dp,
  refractionDp: Dp = 0.dp,
  dispersionDp: Dp = 0.dp,
  stretch: Float = 0f,
  tirGlow: Float = 0f,
  saturation: Float = 1f,
  verticalRefractScale: Float = 1f,
  enabled: Boolean = true,
): Modifier {
  if (!enabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
    return this
  }
  val density = LocalDensity.current
  val bezelPx = with(density) { bezelDp.toPx() }
  val refractionPx = with(density) { refractionDp.toPx() }
  val dispersionPx = with(density) { dispersionDp.toPx() }
  if (
    magnification <= 1.001f &&
    refractionPx <= 0.1f &&
    dispersionPx <= 0.1f &&
    tirGlow <= 0.01f &&
    abs(saturation - 1f) <= 0.02f
  ) {
    return this
  }
  val effect = rememberLiquidGlassShaderEffect(
    widthPx = sizePx.width.toFloat(),
    heightPx = sizePx.height.toFloat(),
    focalX = focalX,
    focalY = focalY,
    magnification = magnification,
    bezelPx = bezelPx,
    refractionPx = refractionPx,
    dispersionPx = dispersionPx,
    stretch = stretch,
    tirGlow = tirGlow,
    saturation = saturation,
    verticalRefractScale = verticalRefractScale,
  ) ?: return this
  return this.graphicsLayer {
    renderEffect = effect
  }
}

/**
 * Renders the Liquid Glass capsule optical perimeter:
 * crisp upper specular highlight, subtle inner meniscus edge,
 * and prismatic TIR edge glints along the curved left & right walls.
 */
fun DrawScope.drawLiquidGlassDropletRim(
  accentColor: Color,
  activeGlow: Float,
) {
  val w = size.width
  val h = size.height
  if (w <= 2f || h <= 2f) return
  val corner = CornerRadius(h / 2f, h / 2f)

  val g = activeGlow.coerceIn(0f, 1f)

  // 1) Crisp top meniscus specular highlight (very subtle, crystal clear)
  drawRoundRect(
    brush = Brush.verticalGradient(
      colors = listOf(
        Color.White.copy(alpha = 0.08f + g * 0.14f),
        Color.White.copy(alpha = 0.015f),
        Color.Transparent,
      ),
      startY = 0f,
      endY = h * 0.26f,
    ),
    cornerRadius = corner,
  )

  // 2) Subtle curved TIR rim glints at left & right capsule ends when sliding
  if (g > 0.02f) {
    drawRoundRect(
      brush = Brush.horizontalGradient(
        0.0f to MioColors.GlassTirCyan.copy(alpha = g * 0.24f),
        0.06f to Color.Transparent,
        0.94f to Color.Transparent,
        1.0f to MioColors.GlassTirWarm.copy(alpha = g * 0.24f),
      ),
      cornerRadius = corner,
    )
  }

  // 3) Thin inner glass thickness shadow lip (symmetric top & bottom)
  val inset = 1.0.dp.toPx()
  drawRoundRect(
    brush = Brush.verticalGradient(
      colors = listOf(
        Color.Black.copy(alpha = 0.12f + g * 0.10f),
        Color.Transparent,
        Color.Black.copy(alpha = 0.12f + g * 0.10f),
      )
    ),
    topLeft = Offset(inset, inset),
    size = Size((w - inset * 2f).coerceAtLeast(0f), (h - inset * 2f).coerceAtLeast(0f)),
    cornerRadius = CornerRadius((h - inset * 2f) / 2f, (h - inset * 2f) / 2f),
    style = Stroke(width = 0.9.dp.toPx()),
  )

  // 4) Crisp bright specular hairline border
  drawRoundRect(
    brush = Brush.linearGradient(
      colors = listOf(
        Color.White.copy(alpha = 0.42f + g * 0.34f),
        MioColors.VideoCallIconIce.copy(alpha = 0.16f + g * 0.22f),
        Color.White.copy(alpha = 0.22f + g * 0.10f),
        accentColor.copy(alpha = 0.12f + g * 0.22f),
        Color.White.copy(alpha = 0.34f + g * 0.32f),
      ),
      start = Offset.Zero,
      end = Offset(w, h),
    ),
    cornerRadius = corner,
    style = Stroke(width = 0.9.dp.toPx()),
  )
}

/**
 * Clean translucent Liquid Glass pill container with crisp specular rim highlight
 * and damped spring press feedback (no milky frozen-glass haze).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LiquidGlassPillSurface(
  modifier: Modifier = Modifier,
  onClick: (() -> Unit)? = null,
  onLongClick: (() -> Unit)? = null,
  accentHighlight: Boolean = false,
  minHeight: Dp = 64.dp,
  focalXFraction: Float = 0.25f,
  content: @Composable BoxScope.() -> Unit,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val isPressed by interactionSource.collectIsPressedAsState()
  val haptic = LocalHapticFeedback.current

  val pressScale by animateFloatAsState(
    targetValue = if (isPressed) MioLiquidPhysics.pillRowPressScale else 1f,
    animationSpec = spring(
      dampingRatio = MioLiquidPhysics.lensPressDamping,
      stiffness = MioLiquidPhysics.lensPressStiffness,
    ),
    label = "LiquidPillPressScale",
  )

  val specularBoost by animateFloatAsState(
    targetValue = if (isPressed) 1f else 0f,
    animationSpec = spring(
      dampingRatio = MioLiquidPhysics.lensMagDamping,
      stiffness = MioLiquidPhysics.lensMagStiffness,
    ),
    label = "LiquidPillSpecular",
  )

  val pillShape = RoundedCornerShape(MioRadii.pill)
  val borderTopColor = if (accentHighlight) {
    MioColors.RoseAccent.copy(alpha = 0.55f + specularBoost * 0.22f)
  } else {
    MioColors.GlassRimBright.copy(alpha = 0.42f + specularBoost * 0.26f)
  }
  val borderBottomColor = if (accentHighlight) {
    MioColors.GlassCausticRose.copy(alpha = 0.30f)
  } else {
    MioColors.GlassRimSubtle
  }

  val clickModifier = when {
    onClick != null && onLongClick != null -> Modifier.combinedClickable(
      interactionSource = interactionSource,
      indication = null,
      onClick = {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onClick()
      },
      onLongClick = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        onLongClick()
      },
    )
    onClick != null -> Modifier.combinedClickable(
      interactionSource = interactionSource,
      indication = null,
      onClick = {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onClick()
      },
    )
    else -> Modifier
  }

  Box(
    modifier = modifier
      .graphicsLayer {
        scaleX = pressScale
        scaleY = pressScale
      }
      .heightIn(min = minHeight)
      .clip(pillShape)
      .background(
        Brush.verticalGradient(
          colors = listOf(
            if (accentHighlight) MioColors.GlassSurfaceElevated else MioColors.GlassSurfaceFill,
            MioColors.GlassBarDeep,
          )
        )
      )
      .drawBehind {
        val corner = CornerRadius(size.height / 2f, size.height / 2f)

        drawRoundRect(
          brush = Brush.verticalGradient(
            colors = listOf(
              Color.White.copy(alpha = 0.08f + specularBoost * 0.08f),
              Color.Transparent,
            ),
            startY = 0f,
            endY = size.height * 0.34f,
          ),
          cornerRadius = corner,
        )

        drawRoundRect(
          color = MioColors.GlassInnerShadow,
          topLeft = Offset(1.dp.toPx(), 1.dp.toPx()),
          size = Size(
            (size.width - 2.dp.toPx()).coerceAtLeast(0f),
            (size.height - 2.dp.toPx()).coerceAtLeast(0f),
          ),
          cornerRadius = corner,
          style = Stroke(width = 0.8.dp.toPx()),
        )
      }
      .border(
        width = 1.dp,
        brush = Brush.linearGradient(
          colors = listOf(borderTopColor, MioColors.GlassRimMid, borderBottomColor),
          start = Offset.Zero,
          end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
        ),
        shape = pillShape,
      )
      .then(clickModifier),
    contentAlignment = Alignment.CenterStart,
    content = content,
  )
}

/**
 * Liquid Glass Search Pill with a single-pass traveling optical lens droplet
 * (zero double-text/double-icon ghosting) and capsule-SDF TIR edge refraction.
 */
@Composable
fun LiquidGlassSearchPill(
  query: String,
  onQueryChange: (String) -> Unit,
  onClear: () -> Unit,
  placeholder: String,
  modifier: Modifier = Modifier,
  inputTestTag: String = "search_tab_input",
) {
  val density = LocalDensity.current
  val scope = rememberCoroutineScope()
  val haptic = LocalHapticFeedback.current
  val rowContentLayer = rememberGraphicsLayer()

  var pillSize by remember { mutableStateOf(IntSize.Zero) }
  var isFocused by remember { mutableStateOf(false) }
  var isPointerDown by remember { mutableStateOf(false) }
  var isSliding by remember { mutableStateOf(false) }
  var showTapDropletPulse by remember { mutableStateOf(false) }
  var rawVelocityX by remember { mutableFloatStateOf(0f) }

  val focalXAnim = remember { Animatable(0.12f) }
  val tapImpulseAnim = remember { Animatable(0f) }

  val focusProgress by animateFloatAsState(
    targetValue = if (isFocused) 1f else 0f,
    animationSpec = spring(
      dampingRatio = MioLiquidPhysics.lensMagDamping,
      stiffness = MioLiquidPhysics.lensMagStiffness,
    ),
    label = "SearchFocusProgress",
  )

  val dropletActive = isPointerDown || isSliding || showTapDropletPulse
  val dropletVisibility by animateFloatAsState(
    targetValue = if (dropletActive) 1f else 0f,
    animationSpec = spring(
      dampingRatio = MioLiquidPhysics.lensMagDamping,
      stiffness = MioLiquidPhysics.lensMagStiffness,
    ),
    label = "SearchDropletVisibility",
  )

  val targetStretch = if (isSliding) {
    (rawVelocityX / MioLiquidPhysics.velocityReferencePx)
      .coerceIn(-1f, 1f) * (MioLiquidPhysics.maxStretchFraction * 0.85f)
  } else {
    0f
  }
  val stretchFactor by animateFloatAsState(
    targetValue = targetStretch,
    animationSpec = spring(
      dampingRatio = 0.65f,
      stiffness = 460f,
    ),
    label = "SearchStretch",
  )

  val containerMagnification = (
    1f +
      0.015f * focusProgress +
      0.015f * maxOf(dropletVisibility, tapImpulseAnim.value.coerceIn(0f, 1f))
    ).coerceIn(MioLiquidPhysics.minMagnification, MioLiquidPhysics.searchBarFocusMaxMag)

  val lensDropletMagnification = (
    1.10f +
      0.10f * maxOf(dropletVisibility, tapImpulseAnim.value.coerceIn(0f, 1f))
    ).coerceIn(MioLiquidPhysics.minMagnification, MioLiquidPhysics.searchLensMaxMag)

  LaunchedEffect(isPointerDown, isSliding, showTapDropletPulse) {
    if (showTapDropletPulse && !isPointerDown && !isSliding) {
      delay(420L)
      showTapDropletPulse = false
    }
  }

  LaunchedEffect(isFocused, isSliding, isPointerDown, showTapDropletPulse) {
    if (!isSliding && !isPointerDown && !showTapDropletPulse) {
      val restingFocalX = if (isFocused) 0.14f else 0.10f
      focalXAnim.animateTo(
        targetValue = restingFocalX,
        animationSpec = spring(
          dampingRatio = MioLiquidPhysics.lensTranslateDamping,
          stiffness = MioLiquidPhysics.lensTranslateStiffness * 0.8f,
        ),
      )
    }
  }

  val pillShape = RoundedCornerShape(MioRadii.pill)

  Box(
    modifier = modifier
      .fillMaxWidth()
      .graphicsLayer {
        scaleX = containerMagnification * (1f + abs(stretchFactor) * 0.10f)
        scaleY = containerMagnification * (1f - abs(stretchFactor) * 0.05f)
      },
  ) {
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .onSizeChanged { pillSize = it }
        .pointerInput(Unit) {
          awaitPointerEventScope {
            var lastX = 0f
            var lastTimeMs = 0L
            while (true) {
              val event = awaitPointerEvent(PointerEventPass.Initial)
              val change = event.changes.firstOrNull() ?: continue
              val width = size.width.coerceAtLeast(1).toFloat()
              val normX = (change.position.x / width).coerceIn(0.08f, 0.92f)

              when {
                change.pressed && !isPointerDown -> {
                  isPointerDown = true
                  isSliding = false
                  showTapDropletPulse = true
                  lastX = change.position.x
                  lastTimeMs = change.uptimeMillis
                  rawVelocityX = 0f
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  scope.launch {
                    focalXAnim.animateTo(
                      targetValue = normX,
                      animationSpec = spring(dampingRatio = 0.68f, stiffness = 540f),
                    )
                  }
                  scope.launch {
                    tapImpulseAnim.snapTo(1f)
                    tapImpulseAnim.animateTo(
                      targetValue = 0f,
                      animationSpec = spring(dampingRatio = 0.64f, stiffness = 300f),
                    )
                  }
                }
                change.pressed && isPointerDown -> {
                  val dx = change.position.x - lastX
                  val dtSec = ((change.uptimeMillis - lastTimeMs).coerceAtLeast(4L)) / 1000f
                  if (abs(dx) > 2.5f) {
                    isSliding = true
                    rawVelocityX = (dx / dtSec).coerceIn(
                      -MioLiquidPhysics.velocityReferencePx,
                      MioLiquidPhysics.velocityReferencePx,
                    )
                  }
                  lastX = change.position.x
                  lastTimeMs = change.uptimeMillis
                  scope.launch { focalXAnim.snapTo(normX) }
                }
                !change.pressed && isPointerDown -> {
                  isPointerDown = false
                  isSliding = false
                  rawVelocityX = 0f
                }
              }
            }
          }
        },
    ) {
      // Base Clear Liquid Glass Surface
      Box(
        modifier = Modifier
          .matchParentSize()
          .clip(pillShape)
          .background(
            Brush.verticalGradient(
              colors = listOf(
                MioColors.GlassSurfaceElevated,
                MioColors.GlassBarDeep,
              )
            )
          )
          .drawBehind {
            val corner = CornerRadius(size.height / 2f, size.height / 2f)
            drawRoundRect(
              brush = Brush.verticalGradient(
                colors = listOf(
                  Color.White.copy(alpha = 0.08f + focusProgress * 0.05f),
                  Color.Transparent,
                ),
                startY = 0f,
                endY = size.height * 0.35f,
              ),
              cornerRadius = corner,
            )
          }
          .border(
            width = 1.dp,
            brush = Brush.linearGradient(
              colors = listOf(
                if (isFocused || dropletActive) MioColors.RoseAccent.copy(alpha = 0.65f) else MioColors.GlassRimBright,
                MioColors.GlassRimMid,
                if (isFocused) MioColors.GlassCausticCool.copy(alpha = 0.45f) else MioColors.GlassRimSubtle,
              ),
              start = Offset.Zero,
              end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
            ),
            shape = pillShape,
          ),
      )

      // Single-source interactive row recorded into rowContentLayer for zero-duplicate lens magnification
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .drawWithContent {
            rowContentLayer.record {
              this@drawWithContent.drawContent()
            }
            drawLayer(rowContentLayer)
          },
      ) {
        SearchPillRowContent(
          query = query,
          onQueryChange = onQueryChange,
          onClear = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClear()
          },
          placeholder = placeholder,
          isFocused = isFocused,
          isDropletActive = dropletActive,
          iconScale = 1f,
          onFocusChanged = { focused ->
            isFocused = focused
            if (focused) {
              showTapDropletPulse = true
              scope.launch {
                tapImpulseAnim.snapTo(0.95f)
                tapImpulseAnim.animateTo(
                  targetValue = 0f,
                  animationSpec = spring(dampingRatio = 0.65f, stiffness = 320f),
                )
              }
            }
          },
          inputTestTag = inputTestTag,
        )
      }
    }

    // Traveling Single-Pass Liquid Glass Lens Droplet (opaque-backed and vertically centered)
    if (pillSize.width > 0 && pillSize.height > 0 && dropletVisibility > 0.04f) {
      val barW = pillSize.width.toFloat()
      val barH = pillSize.height.toFloat()
      val dropletWidthPx = with(density) { 104.dp.toPx() }.coerceAtMost(barW * 0.55f)
      val extraHeightPx = with(density) { 5.dp.toPx() }
      val dropletHeightPx = barH + extraHeightPx
      val dropletWidthDp = with(density) { dropletWidthPx.toDp() }
      val dropletHeightDp = with(density) { dropletHeightPx.toDp() }

      val centerPx = (focalXAnim.value * barW)
        .coerceIn(dropletWidthPx * 0.5f, (barW - dropletWidthPx * 0.5f).coerceAtLeast(dropletWidthPx * 0.5f))
      val leftPx = centerPx - dropletWidthPx * 0.5f
      val dropletSizeInt = IntSize(dropletWidthPx.roundToInt(), dropletHeightPx.roundToInt())

      Box(
        modifier = Modifier
          .matchParentSize(),
        contentAlignment = Alignment.CenterStart,
      ) {
        Box(
          modifier = Modifier
            .offset { IntOffset(leftPx.roundToInt(), 0) }
            .requiredSize(dropletWidthDp, dropletHeightDp)
            .graphicsLayer {
              val pop = 0.94f + 0.06f * dropletVisibility
              scaleX = pop * (1f + abs(stretchFactor) * 0.6f)
              scaleY = pop * (1f - abs(stretchFactor) * MioLiquidPhysics.squashCoupling * 0.6f)
              transformOrigin = TransformOrigin.Center
            }
            .clip(pillShape)
            .drawWithContent {
              drawContent()
              drawLiquidGlassDropletRim(
                accentColor = MioColors.RoseAccent,
                activeGlow = dropletVisibility,
              )
            },
        ) {
          Canvas(
            modifier = Modifier
              .fillMaxSize()
              .liquidGlassLensShader(
                sizePx = dropletSizeInt,
                focalX = 0.5f + stretchFactor * 0.4f,
                focalY = 0.5f,
                magnification = 1f + (lensDropletMagnification - 1f) * dropletVisibility,
                bezelDp = MioLiquidPhysics.tabsBezelDp.dp,
                refractionDp = 5.dp * dropletVisibility,
                dispersionDp = 3.8.dp * dropletVisibility,
                stretch = stretchFactor,
                tirGlow = dropletVisibility * 0.65f,
                saturation = 1f,
                verticalRefractScale = 0f,
                enabled = dropletVisibility > 0.04f,
              ),
          ) {
            drawRect(MioColors.PureBlack)
            drawRect(MioColors.GlassLensFill.copy(alpha = 0.08f))
            translate(left = -leftPx, top = extraHeightPx * 0.5f) {
              drawLayer(rowContentLayer)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun SearchPillRowContent(
  query: String,
  onQueryChange: (String) -> Unit,
  onClear: () -> Unit,
  placeholder: String,
  isFocused: Boolean,
  isDropletActive: Boolean,
  iconScale: Float,
  onFocusChanged: (Boolean) -> Unit,
  inputTestTag: String,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = 56.dp)
      .padding(horizontal = 16.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier = Modifier
        .size(32.dp)
        .graphicsLayer {
          scaleX = iconScale
          scaleY = iconScale
        }
        .clip(CircleShape)
        .background(
          Brush.radialGradient(
            colors = listOf(
              if (isFocused || isDropletActive) MioColors.RoseAccent.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f),
              Color.Transparent,
            )
          )
        ),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = Icons.Outlined.Search,
        contentDescription = "Search",
        tint = if (isFocused || query.isNotEmpty()) {
          MioColors.RoseAccent
        } else {
          MioColors.PrimaryText.copy(alpha = 0.90f)
        },
        modifier = Modifier.size(20.dp),
      )
    }

    Spacer(modifier = Modifier.width(10.dp))

    Box(
      modifier = Modifier.weight(1f),
      contentAlignment = Alignment.CenterStart,
    ) {
      if (query.isEmpty()) {
        Text(
          text = placeholder,
          style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
          color = MioColors.MutedText,
        )
      }
      BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = {}),
        textStyle = MaterialTheme.typography.bodyLarge.copy(
          fontSize = 15.sp,
          fontWeight = FontWeight.Medium,
          color = MioColors.PrimaryText,
        ),
        cursorBrush = SolidColor(MioColors.RoseAccent),
        modifier = Modifier
          .fillMaxWidth()
          .onFocusChanged { onFocusChanged(it.isFocused) }
          .then(if (inputTestTag.isNotEmpty()) Modifier.testTag(inputTestTag) else Modifier),
      )
    }

    AnimatedVisibility(
      visible = query.isNotEmpty(),
      enter = fadeIn() + scaleIn(initialScale = 0.78f),
      exit = fadeOut() + scaleOut(targetScale = 0.78f),
    ) {
      Surface(
        onClick = onClear,
        shape = CircleShape,
        color = Color.White.copy(alpha = 0.12f),
        modifier = Modifier.size(30.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = Icons.Outlined.Close,
            contentDescription = "Clear",
            tint = MioColors.PrimaryText,
            modifier = Modifier.size(16.dp),
          )
        }
      }
    }
  }
}
