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
  uniform float uCornerRadiusPx;

  half4 main(float2 fragCoord) {
    float2 safeRes = max(uResolution, float2(2.0));
    float2 halfSize = safeRes * 0.5;
    float maxRadius = max(min(halfSize.x, halfSize.y), 1.0);
    float radius = (uCornerRadiusPx > 0.5) ? clamp(uCornerRadiusPx, 1.0, maxRadius) : maxRadius;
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
    // Max deflection for n=1.5 is sqrt(1.5^2 - 1) = 1.118034; slightly fuller shoulder curve for richer meniscus bend
    float bezelMag = inBezel * pow(clamp(deflection / 1.118034, 0.0, 1.0), 0.80);

    float mag = clamp(uMagnification, 1.0, 1.45);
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

    // Single clean optical sample unless explicit dispersion is requested (zero red/blue color fringing)
    half3 rgb;
    half outA;
    if (uDispersionPx > 0.01) {
      float endBoost = 0.45 + 0.55 * abs(normal.x);
      float2 dispVec = refractDir * (bezelMag * endBoost * uDispersionPx);
      float2 coordR = clamp(baseCoord + dispVec, float2(0.5), safeRes - float2(0.5));
      float2 coordG = clamp(baseCoord, float2(0.5), safeRes - float2(0.5));
      float2 coordB = clamp(baseCoord - dispVec, float2(0.5), safeRes - float2(0.5));
      half4 sR = composable.eval(coordR);
      half4 sG = composable.eval(coordG);
      half4 sB = composable.eval(coordB);
      outA = clamp(max(sG.a, max(sR.a, sB.a)), 0.0, 1.0);
      rgb = half3(min(sR.r, outA), min(sG.g, outA), min(sB.b, outA));
    } else {
      float2 coord = clamp(baseCoord, float2(0.5), safeRes - float2(0.5));
      half4 s = composable.eval(coord);
      outA = clamp(s.a, 0.0, 1.0);
      rgb = clamp(s.rgb, half3(0.0), half3(outA));
    }

    // Adaptive glass saturation boost (LiquidLens: saturate(1.4..1.8))
    if (abs(uSaturation - 1.0) > 0.01 && outA > 0.001) {
      half3 unpremul = rgb / outA;
      half luma = dot(unpremul, half3(0.2126, 0.7152, 0.0722));
      half3 satRgb = clamp(mix(half3(luma), unpremul, half(clamp(uSaturation, 0.8, 2.5))), half3(0.0), half3(1.0));
      rgb = satRgb * outA;
    }

    return half4(rgb.r, rgb.g, rgb.b, outA);
  }
"""

@RequiresApi(Build.VERSION_CODES.S)
@Composable
fun rememberBackdropBlurEffect(radiusDp: Dp): androidx.compose.ui.graphics.RenderEffect? {
  val density = LocalDensity.current
  val rawRadiusPx = with(density) { radiusDp.toPx() }.coerceAtLeast(0f)
  if (rawRadiusPx < 0.5f) return null
  val quantizedRadiusPx = ((rawRadiusPx * 2f).roundToInt().coerceAtLeast(1)) / 2f
  return remember(quantizedRadiusPx) {
    runCatching {
      RenderEffect.createBlurEffect(quantizedRadiusPx, quantizedRadiusPx, Shader.TileMode.CLAMP).asComposeRenderEffect()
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
  cornerRadiusPx: Float,
): androidx.compose.ui.graphics.RenderEffect? {
  val shader = remember {
    runCatching { RuntimeShader(LIQUID_GLASS_CAPSULE_AGSL_SHADER) }.getOrNull()
  } ?: return null

  if (widthPx <= 2f || heightPx <= 2f) return null

  val safeFocalX = focalX.coerceIn(0.15f, 0.85f)
  val safeFocalY = focalY.coerceIn(0.15f, 0.85f)
  val safeMag = magnification.coerceIn(MioLiquidPhysics.minMagnification, 1.45f)
  val safeBezel = bezelPx.coerceIn(2f, minOf(widthPx, heightPx) * 0.5f)
  val safeRefraction = refractionPx.coerceIn(0f, 120f)
  val safeDispersion = dispersionPx.coerceIn(0f, 32f)
  val safeStretch = stretch.coerceIn(-MioLiquidPhysics.maxStretchFraction, MioLiquidPhysics.maxStretchFraction)
  val safeTir = tirGlow.coerceIn(0f, 1f)
  val safeSat = saturation.coerceIn(0.8f, 2.5f)
  val safeVScale = verticalRefractScale.coerceIn(0f, 1f)
  val safeCornerRadius = cornerRadiusPx.coerceAtLeast(0f)

  val qFocalX = (safeFocalX * 200f).roundToInt()
  val qFocalY = (safeFocalY * 200f).roundToInt()
  val qMag = (safeMag * 200f).roundToInt()
  val qBezel = (safeBezel * 4f).roundToInt()
  val qRefraction = (safeRefraction * 4f).roundToInt()
  val qDispersion = (safeDispersion * 4f).roundToInt()
  val qStretch = (safeStretch * 200f).roundToInt()
  val qTir = (safeTir * 100f).roundToInt()
  val qSat = (safeSat * 100f).roundToInt()
  val qVScale = (safeVScale * 100f).roundToInt()
  val qCornerRadius = (safeCornerRadius * 2f).roundToInt()

  return remember(
    shader,
    widthPx.roundToInt(),
    heightPx.roundToInt(),
    qFocalX,
    qFocalY,
    qMag,
    qBezel,
    qRefraction,
    qDispersion,
    qStretch,
    qTir,
    qSat,
    qVScale,
    qCornerRadius,
  ) {
    runCatching {
      shader.setFloatUniform("uResolution", widthPx, heightPx)
      shader.setFloatUniform("uFocal", safeFocalX, safeFocalY)
      shader.setFloatUniform("uMagnification", safeMag)
      shader.setFloatUniform("uBezelPx", safeBezel)
      shader.setFloatUniform("uRefractionPx", safeRefraction)
      shader.setFloatUniform("uDispersionPx", safeDispersion)
      shader.setFloatUniform("uStretch", safeStretch)
      shader.setFloatUniform("uTirGlow", safeTir)
      shader.setFloatUniform("uSaturation", safeSat)
      shader.setFloatUniform("uVerticalRefractScale", safeVScale)
      shader.setFloatUniform("uCornerRadiusPx", safeCornerRadius)
      RenderEffect.createRuntimeShaderEffect(shader, "composable").asComposeRenderEffect()
    }.getOrNull()
  }
}

/**
 * Applies API 33+ AGSL capsule-SDF or rounded-rect convex squircle + Snell's law edge refraction,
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
  cornerRadiusDp: Dp? = null,
  enabled: Boolean = true,
): Modifier {
  if (!enabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
    return this
  }
  val density = LocalDensity.current
  val bezelPx = with(density) { bezelDp.toPx() }
  val refractionPx = with(density) { refractionDp.toPx() }
  val dispersionPx = with(density) { dispersionDp.toPx() }
  val cornerRadiusPx = cornerRadiusDp?.let { with(density) { it.toPx() } } ?: 0f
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
    cornerRadiusPx = cornerRadiusPx,
  ) ?: return this
  return this.graphicsLayer {
    renderEffect = effect
  }
}

/**
 * Renders a clean, uniform iOS Liquid Glass capsule perimeter:
 * subtle inner meniscus depth shadow and an even neutral hairline rim
 * with zero white edge glare or colored rim lights.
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

  // 1) Thin inner glass thickness shadow lip (symmetric top & bottom)
  val inset = 1.0.dp.toPx()
  drawRoundRect(
    brush = Brush.verticalGradient(
      colors = listOf(
        Color.Black.copy(alpha = 0.12f + g * 0.06f),
        Color.Transparent,
        Color.Black.copy(alpha = 0.12f + g * 0.06f),
      )
    ),
    topLeft = Offset(inset, inset),
    size = Size((w - inset * 2f).coerceAtLeast(0f), (h - inset * 2f).coerceAtLeast(0f)),
    cornerRadius = CornerRadius((h - inset * 2f) / 2f, (h - inset * 2f) / 2f),
    style = Stroke(width = 0.85.dp.toPx()),
  )

  // 2) Uniform, subtle neutral glass hairline border (matches clean right-side edge evenly)
  drawRoundRect(
    color = Color.White.copy(alpha = 0.13f + g * 0.07f),
    cornerRadius = corner,
    style = Stroke(width = 0.85.dp.toPx()),
  )
}

/**
 * Renders crisp specular rim highlights and inner glass thickness bevel around a rounded-rectangle
 * liquid glass tray contour.
 */
fun DrawScope.drawLiquidGlassRoundedRim(
  cornerRadiusDp: Dp,
  activeHighlight: Float = 0f,
) {
  val w = size.width
  val h = size.height
  if (w <= 2f || h <= 2f) return
  val radiusPx = cornerRadiusDp.toPx().coerceAtMost(minOf(w, h) * 0.5f)
  val corner = CornerRadius(radiusPx, radiusPx)
  val g = activeHighlight.coerceIn(0f, 1f)

  // 1) Inner glass meniscus thickness bevel lip (bright top sheen, soft shadow bottom)
  val inset = 1.1.dp.toPx()
  val innerRadius = (radiusPx - inset).coerceAtLeast(1f)
  drawRoundRect(
    brush = Brush.verticalGradient(
      colors = listOf(
        Color.White.copy(alpha = 0.20f + g * 0.08f),
        Color.Transparent,
        Color.Black.copy(alpha = 0.20f),
        Color.White.copy(alpha = 0.14f + g * 0.05f),
      )
    ),
    topLeft = Offset(inset, inset),
    size = Size((w - inset * 2f).coerceAtLeast(0f), (h - inset * 2f).coerceAtLeast(0f)),
    cornerRadius = CornerRadius(innerRadius, innerRadius),
    style = Stroke(width = 1.0.dp.toPx()),
  )

  // 2) Diagonal glossy outer specular rim highlight matching curved glass lenses
  drawRoundRect(
    brush = Brush.linearGradient(
      colors = listOf(
        MioColors.ContextMenuRimHighlightCorner.copy(alpha = (MioColors.ContextMenuRimHighlightCorner.alpha + g * 0.10f).coerceAtMost(0.85f)),
        MioColors.ContextMenuRimMid,
        MioColors.ContextMenuRimBottom,
        MioColors.ContextMenuRimTop.copy(alpha = (MioColors.ContextMenuRimTop.alpha + g * 0.10f).coerceAtMost(0.80f)),
      ),
      start = Offset.Zero,
      end = Offset(w, h),
    ),
    cornerRadius = corner,
    style = Stroke(width = 1.05.dp.toPx()),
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
  val uniformBorderColor = if (accentHighlight) {
    MioColors.GlassRimBright.copy(alpha = 0.24f + specularBoost * 0.08f)
  } else {
    MioColors.GlassRimSubtle.copy(alpha = 0.13f + specularBoost * 0.07f)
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
        width = 0.85.dp,
        color = uniformBorderColor,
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
            var downPos = Offset.Zero
            var lastX = 0f
            var lastTimeMs = 0L
            var lockedHorizontal = false
            val horizontalLockThresholdPx = minOf(viewConfiguration.touchSlop * 0.35f, 8f)
            while (true) {
              val event = awaitPointerEvent(PointerEventPass.Initial)
              val change = event.changes.firstOrNull() ?: continue
              val width = size.width.coerceAtLeast(1).toFloat()
              val normX = (change.position.x / width).coerceIn(0.08f, 0.92f)

              when {
                change.pressed && !isPointerDown -> {
                  isPointerDown = true
                  isSliding = false
                  lockedHorizontal = false
                  showTapDropletPulse = true
                  downPos = change.position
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
                  val totalDx = change.position.x - downPos.x
                  if (!lockedHorizontal && abs(totalDx) > horizontalLockThresholdPx) {
                    lockedHorizontal = true
                  }
                  if (lockedHorizontal) {
                    change.consume()
                  }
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
                  if (lockedHorizontal) {
                    change.consume()
                  }
                  isPointerDown = false
                  isSliding = false
                  lockedHorizontal = false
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
          .border(
            width = 0.85.dp,
            color = if (isFocused || dropletActive) {
              Color.White.copy(alpha = 0.22f)
            } else {
              MioColors.GlassRimSubtle
            },
            shape = pillShape,
          ),
      )

      // Single-source interactive row recorded into rowContentLayer for zero-duplicate lens magnification
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .drawWithContent {
            if (size.width >= 1f && size.height >= 1f) {
              rowContentLayer.record {
                this@drawWithContent.drawContent()
              }
              if (rowContentLayer.size.width > 0 && rowContentLayer.size.height > 0) {
                drawLayer(rowContentLayer)
              } else {
                drawContent()
              }
            } else {
              drawContent()
            }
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
      val dropletSizeInt = IntSize(
        dropletWidthPx.roundToInt().coerceAtLeast(2),
        dropletHeightPx.roundToInt().coerceAtLeast(2),
      )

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
                refractionDp = 8.5.dp * dropletVisibility,
                dispersionDp = 0.dp,
                stretch = stretchFactor,
                tirGlow = 0f,
                saturation = 1f,
                verticalRefractScale = 0f,
                enabled = dropletVisibility > 0.04f,
              ),
          ) {
            drawRect(MioColors.PureBlack)
            drawRect(MioColors.GlassLensFill.copy(alpha = 0.08f))
            if (rowContentLayer.size.width > 0 && rowContentLayer.size.height > 0) {
              translate(left = -leftPx, top = extraHeightPx * 0.5f) {
                drawLayer(rowContentLayer)
              }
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
