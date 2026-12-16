package com.mio.app.ui.voice

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Configuration matching the React Bits <Strands /> preset:
 * glass={false}, energy={0.6}, colors={["#ff2a1f","#f43f5e","#5721ad"]},
 * amplitude={1.55}, waviness={1.3}, thickness={1.3}, spread={1.25},
 * glow={1.4}, taper={1.15}, hueShift={0.21}, listening
 */
@Immutable
internal data class MioStrandsPreset(
    val colors: List<Color> = listOf(
        Color(0xFFFF2A1F),
        Color(0xFFF43F5E),
        Color(0xFF5721AD),
    ),
    val count: Int = 3,
    val speed: Float = 1.0f,
    val amplitude: Float = 1.55f,
    val waviness: Float = 1.3f,
    val thickness: Float = 1.3f,
    val glow: Float = 1.4f,
    val taper: Float = 1.15f,
    val spread: Float = 1.25f,
    val hueShift: Float = 0.21f,
    val intensity: Float = 1.0f,
    val saturation: Float = 1.0f,
    val scale: Float = 1.0f,
    val glass: Boolean = false,
    val glassSize: Float = 1.0f,
    val refraction: Float = 1.0f,
    val dispersion: Float = 1.0f,
    val rim: Float = 1.0f,
    val energy: Float = 0.6f,
    val listening: Boolean = true,
    val lightMode: Boolean = false,
)

/**
 * Holds smoothed motion/activity state matching the React Bits <Strands /> animation loop.
 */
internal class MioStrandsMotionState {
    var clock: Float = 0f
    var pace: Float = 0f
    var activity: Float = 0.6f
    var speechT: Float = 0f
    var intro: Float = 1f
    private var introElapsed: Float = 0f

    fun reset() {
        clock = 0f
        pace = 0f
        activity = 0.5f
        speechT = 0f
        intro = 0.2f
        introElapsed = 0f
    }

    fun step(
        dt: Float,
        voiceLevel: Float,
        preset: MioStrandsPreset,
        isRecording: Boolean,
        immediateIntro: Boolean = false,
    ) {
        val safeDt = dt.coerceIn(0f, 0.05f)
        if (immediateIntro) {
            intro = 1f
        } else {
            introElapsed = (introElapsed + safeDt).coerceAtMost(0.95f)
            val t = (introElapsed / 0.95f).coerceIn(0f, 1f)
            intro = 0.2f + 0.8f * (1f - (1f - t).pow(3))
        }

        if (preset.listening && isRecording) {
            speechT += safeDt
        }

        val clampedVoice = voiceLevel.coerceIn(0f, 1f)
        val idleSpeech = if (preset.listening && isRecording) speechPulse(speechT) * 0.28f else 0f
        // Combine React Bits baseline energy (0.6) with responsive mic amplitude boost.
        val voiceDriven = if (clampedVoice > 0.01f) {
            preset.energy + clampedVoice * 0.55f
        } else {
            max(preset.energy, preset.energy * 0.85f + idleSpeech)
        }
        val target = voiceDriven.coerceIn(0f, 1.2f)

        val actTau = if (target > activity) 0.12f else 0.4f
        activity += (target - activity) * (1f - exp(-safeDt / actTau))
        pace += (min(1f, activity) - pace) * (1f - exp(-safeDt / 0.8f))
        clock += safeDt * preset.speed * (0.6f + 1.6f * pace)
    }

    private fun speechPulse(t: Float): Float {
        val phrase = smooth(-0.8f, -0.3f, 0.6f * sin(t * 2.7f) + 0.5f * sin(t * 1.53f + 1.2f))
        val syllable = max(0f, sin(t * 17f + 1.6f * sin(t * 5.3f)))
        val stress = 0.6f + 0.4f * sin(t * 3.7f + 0.7f)
        return phrase * (0.35f + 0.65f * syllable) * (0.25f + stress)
    }

    private fun smooth(a: Float, b: Float, x: Float): Float {
        val k = ((x - a) / (b - a)).coerceIn(0f, 1f)
        return k * k * (3f - 2f * k)
    }
}

private const val ROLES = 7

private fun buildRolePalette(colors: List<Color>): FloatArray {
    val src = if (colors.isEmpty()) {
        MioStrandsPreset().colors
    } else {
        colors
    }
    val out = FloatArray(ROLES * 3)
    for (i in 0 until ROLES) {
        val t = if (src.size > 1) (i.toFloat() / (ROLES - 1)) * (src.size - 1) else 0f
        val a = floor(t).toInt().coerceIn(0, src.lastIndex)
        val b = min(a + 1, src.lastIndex)
        val f = t - a
        val ca = src[a]
        val cb = src[b]
        out[i * 3 + 0] = ca.red + (cb.red - ca.red) * f
        out[i * 3 + 1] = ca.green + (cb.green - ca.green) * f
        out[i * 3 + 2] = ca.blue + (cb.blue - ca.blue) * f
    }
    return out
}

// AGSL port of React Bits <Strands /> fragment shader for Android 13+ (API 33+).
private const val STRANDS_AGSL_SHADER = """
uniform float2 uResolution;
uniform float2 uCenter;
uniform float uBoxHeight;
uniform float3 uMotion;
uniform float uLevel;
uniform float3 uColor0;
uniform float3 uColor1;
uniform float3 uColor2;
uniform float3 uColor3;
uniform float3 uColor4;
uniform float3 uColor5;
uniform float3 uColor6;
uniform float uCount;
uniform float uAmplitude;
uniform float uWaviness;
uniform float uThickness;
uniform float uGlow;
uniform float uTaper;
uniform float uSpread;
uniform float uHueShift;
uniform float uIntensity;
uniform float uSaturation;
uniform float uScale;
uniform float uGlass;
uniform float uRadius;
uniform float uRefraction;
uniform float uDispersion;
uniform float uRim;
uniform float2 uLean;
uniform float uIntro;
uniform float uPulse;
uniform float uLight;
uniform float uOpacity;

const float PI = 3.14159265;

float safeTanh(float x) {
  float cx = clamp(x, -10.0, 10.0);
  float ep = exp(cx);
  float em = exp(-cx);
  return (ep - em) / (ep + em);
}

float3 hueRotate(float3 c, float a) {
  float3x3 toYiq = float3x3(
    0.299, 0.596, 0.211,
    0.587, -0.274, -0.523,
    0.114, -0.322, 0.312
  );
  float3x3 toRgb = float3x3(
    1.0, 1.0, 1.0,
    0.956, -0.272, -1.106,
    0.621, -0.647, 1.703
  );
  float3 yiq = toYiq * c;
  float ca = cos(a);
  float sa = sin(a);
  yiq.yz = float2x2(ca, sa, -sa, ca) * yiq.yz;
  return max(toRgb * yiq, 0.0);
}

float3 grade(float3 c) {
  float g = dot(c, float3(0.2126, 0.7152, 0.0722));
  c = clamp(mix(float3(g), c, 1.5 * uSaturation), 0.0, 1.0);
  return hueRotate(c, uHueShift * 6.2831853);
}

float3 lightInk(float3 L, float halo, float3 body) {
  float3 Lg = grade(L);
  float lum = dot(Lg, float3(0.2126, 0.7152, 0.0722));
  float cov = 1.0 - exp(-lum * 2.6);
  float3 hue = Lg / max(max(Lg.r, max(Lg.g, Lg.b)), 1e-4);
  float white = pow(max(clamp(min(hue.r, min(hue.g, hue.b)), 0.0, 1.0), 1e-5), 1.4);
  float3 ink = pow(max(hue, float3(1e-5)), float3(2.2)) * 0.88;
  float coreAmt = white * smoothstep(0.05, 2.2, lum) * 0.92;
  float3 cream = mix(mix(uColor3, float3(1.0), 0.3), float3(1.0, 0.985, 0.95), smoothstep(1.2, 3.5, lum));
  float3 c = mix(body, float3(0.66, 0.69, 0.76), halo * 0.32);
  c = mix(c, ink, cov * (1.0 - white));
  return mix(c, cream, clamp(coreAmt, 0.0, 1.0));
}

float sstep(float a, float b, float x) {
  float t = clamp((x - a) / (b - a), 0.0, 1.0);
  return t * t * (3.0 - 2.0 * t);
}

float erfa(float x) {
  float a = abs(x);
  float t = 1.0 / (1.0 + 0.3275911 * a);
  float y = 1.0 - ((((1.061405429 * t - 1.453152027) * t + 1.421413741) * t - 0.284496736) * t + 0.254829592) * t * exp(-a * a);
  return x < 0.0 ? -y : y;
}

float3 grad4(float3 c0, float3 c1, float3 c2, float3 c3, float p1, float p2, float f) {
  float3 c = mix(c0, c1, sstep(0.0, p1, f));
  c = mix(c, c2, sstep(p1, p2, f));
  return mix(c, c3, sstep(p2, 1.0, f));
}

float2 sheetW(float tt, float H, float sig, float sigB, float ridges) {
  float ew = 0.04 * uThickness;
  float res0 = 0.0;
  float res1 = 0.0;
  for (int pass = 0; pass < 2; pass++) {
    float sg = pass == 0 ? sig : sigB;
    float fill = 0.5 * (erfa(tt / sg) - erfa((tt - H) / sg)) / H;
    float se = sqrt(sg * sg + 0.25 * ew * ew * H * H);
    float de = (tt - H + 0.5 * ew * H) / se;
    float eg = exp(-de * de) / (se * 1.7724539);
    float rgw = sqrt(sg * sg + 0.0025 * H * H);
    float d1 = (tt - 0.45 * H) / rgw;
    float d2 = (tt - 0.241 * H) / rgw;
    float rid = 0.04 * (exp(-d1 * d1) * step(1.5, ridges) + 0.7 * exp(-d2 * d2) * step(2.5, ridges)) / (rgw * 1.7724539);
    float v = 0.6 * fill * (1.0 - 0.55 * uLight) + (1.6 * ew * 0.886 * eg + rid) * (1.0 + 1.3 * uLight);
    if (pass == 0) res0 = v;
    else res1 = v;
  }
  return float2(res0, res1);
}

float axis(float x) {
  float a = uAmplitude;
  return -0.2318 + uLean.y * 0.06 + (-0.2394 + uLean.x * 0.1) * x + 0.2815 * a * x * x + 0.3368 * a * x * x * x;
}

float softp(float z) {
  return 0.03 * log(1.0 + exp(clamp(z / 0.03, -60.0, 60.0)));
}

float4 lightSample(float2 u, float fp, float bend, float level) {
  float amp = level < 0.65 ? mix(0.25, 1.0, sstep(0.0, 0.65, level)) : mix(1.0, 1.12, (level - 0.65) / 0.35);
  float grow = clamp((amp - 0.25) / 0.75, 0.0, 1.25);
  float x = u.x / uScale;
  float uy = u.y;
  float ya = axis(x);
  float taper = max(uTaper, 0.05);
  float bx = 0.0437 + uMotion.z + uLean.x * 0.08;
  float bxArg = (x - bx) / (0.6879 * taper);
  float bump = exp(-(bxArg * bxArg));
  float hW = 0.02 + softp(-0.12 + 0.5324 * uAmplitude * grow * uMotion.y * bump - 0.02);
  float k = 1.0 * uWaviness;
  float cphi = cos(0.5 * PI + k * (x + 0.0664) + uMotion.x);
  float envArg = (x - 0.0634) / 0.6873;
  float envC = (0.0886 + 0.3 * exp(-(envArg * envArg))) * uSpread * grow;
  float hC = -envC * safeTanh(cphi / 0.6);
  float cphiRatio = cphi / 0.5;
  float th = 0.051 * uThickness * exp(-(cphiRatio * cphiRatio));
  float sigBase = 0.005 + 0.05 * bend;
  float sig = sqrt(sigBase * sigBase + fp * fp + th * th);
  float glowClamp = max(uGlow, 0.05);
  float sigB = sqrt(0.0064 * glowClamp * glowClamp + fp * fp + th * th);
  float mendArg = max(abs((x + 0.0421) / (0.4235 * taper)), 1e-5);
  float mend = exp(-pow(mendArg, 2.2689));

  float3 red = uColor0;
  float3 orange = uColor1;
  float3 warmWhite = uColor3;
  float3 cyan = uColor4;
  float3 blue = uColor5;
  float3 deep = uColor6;
  float3 amber = uColor2;
  float3 orangeEdge = orange * float3(1.0, 0.85, 0.77);
  float3 coolCore = mix(warmWhite, float3(1.0, 1.0, 0.7), 0.6);
  float3 mint = clamp(mix(cyan, warmWhite, 0.35) * float3(0.92, 1.05, 0.95), 0.0, 1.0);

  float ridges = uCount;
  float glow = max(uGlow, 0.0);
  float3 L = float3(0.0);
  float3 Lb = float3(0.0);
  {
    float H = max(abs(hW), 1e-4);
    float tt = uy - ya;
    float2 w = sheetW(tt, H, sig, sigB, ridges);
    float f = clamp(tt / H, 0.0, 1.0);
    float3 c = grad4(warmWhite, amber, orange, orangeEdge, 0.2351, 0.5643, f);
    c = mix(c, red, sstep(0.75, 1.0, f) * sstep(0.196, 0.3376, hW));
    float3 mean = (grad4(warmWhite, amber, orange, orangeEdge, 0.2351, 0.5643, 0.1)
      + grad4(warmWhite, amber, orange, orangeEdge, 0.2351, 0.5643, 0.35)
      + grad4(warmWhite, amber, orange, orangeEdge, 0.2351, 0.5643, 0.6)
      + grad4(warmWhite, amber, orange, orangeEdge, 0.2351, 0.5643, 0.9)) * 0.25;
    L += mix(c, mean, sstep(0.3, 1.2, sig / H)) * (w.x * 0.2101 * mend);
    Lb += mix(c, mean, sstep(0.3, 1.2, sigB / H)) * (w.y * 0.2101 * mend);
  }
  {
    float H = max(abs(hC), 1e-4);
    float tt = (uy - ya) * (hC >= 0.0 ? 1.0 : -1.0);
    float2 w = sheetW(tt, H, sig, sigB, 1.0);
    float f = clamp(tt / H, 0.0, 1.0);
    float3 c = grad4(coolCore, cyan, blue, deep, 0.15, 0.7931, f);
    float3 mean = (grad4(coolCore, cyan, blue, deep, 0.15, 0.7931, 0.1)
      + grad4(coolCore, cyan, blue, deep, 0.15, 0.7931, 0.35)
      + grad4(coolCore, cyan, blue, deep, 0.15, 0.7931, 0.6)
      + grad4(coolCore, cyan, blue, deep, 0.15, 0.7931, 0.9)) * 0.25;
    L += mix(c, mean, sstep(0.3, 1.2, sig / H)) * (w.x * 0.28 * mend);
    Lb += mix(c, mean, sstep(0.3, 1.2, sigB / H)) * (w.y * 0.28 * mend);
  }

  float3 G = float3(0.0);
  float wh = sqrt(0.0256 + envC * envC * cphi * cphi);
  float dg = (uy - ya) / wh;
  G += float3(1.0, 0.97, 0.92) * (exp(-(dg * dg)) * 0.0315 / wh * mend * glow);
  float nx = -0.0664 - uMotion.x / k + 0.2168;
  float bxx = (x - nx) / 0.1849;
  float byy = (uy - axis(nx) - 0.0333) / (0.0544 * mix(0.7, 1.0, min(amp, 1.0)));
  G += mint * (exp(-(bxx * bxx) - (byy * byy)) * 1.4 * glow * sstep(0.0, 0.6, amp));

  float hb = (uy - ya - 0.3 * hW) / (0.07 + 0.45 * hW + 0.3 * envC);
  float halo = exp(-(hb * hb)) * mend * smoothstep(0.0, 0.3, uIntro);
  float3 total = L + 0.16 * glow * Lb + 1.16 * G;
  float3 result = total * 2.4 * uIntensity * smoothstep(0.0, 0.3, uIntro) * sstep(uIntro * 1.6, uIntro * 1.6 - 0.5, abs(x));
  return float4(result, halo);
}

float4 remap(float2 p, float f) {
  float r = min(length(p), 0.9995);
  float bend = pow(max(r, 1e-5), 5.17);
  float k = clamp(uRefraction, 0.0, 1.8);
  float sc = (1.0 - 0.278 * k * (1.0 - bend)) * (1.0 - 0.632 * k * bend) / (1.0 - 0.278 * k);
  float2 outP = p * sc * f;
  return float4(outP.x, outP.y, r, bend);
}

half4 main(float2 fragCoord) {
  float2 res = max(uResolution, float2(1.0));
  float minDim = max(min(res.x, uBoxHeight), 1.0);
  // Flip Y so +Y points upward like WebGL gl_FragCoord.
  float2 p = float2(fragCoord.x - uCenter.x, uCenter.y - fragCoord.y) / minDim;
  float level = clamp(uLevel, 0.0, 1.0);
  float appear = smoothstep(0.0, 0.35, uIntro);

  if (uGlass > 0.5) {
    float R = uRadius * mix(0.94, 1.0, uIntro) * (1.0 + 0.03 * uPulse);
    float px = 1.0 / max(minDim * R, 1.0);
    float2 pc = p / max(R, 1e-4);
    float rho = length(pc);
    if (rho > 1.0 + 2.0 * px) {
      float rhoArg = (rho - 0.985) / 0.07;
      float sh = uLight * 0.07 * exp(-(rhoArg * rhoArg)) * smoothstep(-0.6, 0.4, -pc.y) * appear * uOpacity;
      return half4(0.0, 0.0, 0.0, sh);
    }
    float4 rm = remap(pc, 1.0);
    float2 u = rm.xy;
    float r = rm.z;
    float bend = rm.w;
    float fp = 0.5 * px;
    float4 ls = lightSample(u, fp, bend, level);
    float3 L = ls.rgb;
    float halo = ls.a;
    float ca = 0.02 * uDispersion * bend;
    if (ca > 0.0015) {
      L.r = lightSample(remap(pc, 1.0 - ca).xy, fp, bend, level).r;
      L.b = lightSample(remap(pc, 1.0 + ca).xy, fp, bend, level).b;
    }
    float3 col = 1.0 - exp(-L);
    float2 d = pc / max(rho, 1e-6);
    float key = 0.4 * pow(max(0.0, d.x * 0.94 - d.y * 0.34), 6.0)
      + 0.2 * pow(max(0.0, -d.x * 0.5 + d.y * 0.87), 6.0);
    float ringArg = (r - 0.985) / 0.011;
    float ring = exp(-(ringArg * ringArg));
    float hzk = 0.25 + 0.7 * pow(max(0.0, -d.x * 0.6 + d.y * 0.8), 2.0)
      + pow(max(0.0, d.x * 0.8 - d.y * 0.6), 2.0);
    float hazeArg = (1.0 - r) / 0.09;
    float haze = exp(-(hazeArg * hazeArg)) * hzk * 0.13 * uRim;
    float3 orb;
    if (uLight > 0.5) {
      float lz = dot(d * r, float2(-0.55, 0.83));
      float3 body = mix(float3(0.885, 0.893, 0.915), float3(0.972, 0.975, 0.983), 0.5 + 0.5 * lz);
      float fres = smoothstep(0.8, 1.0, r);
      body = mix(body, float3(0.82, 0.83, 0.86), fres * fres * 0.5);
      orb = lightInk(L, halo, body);
      float specArg = (r - 0.955) / 0.03;
      float spec = exp(-(specArg * specArg)) * pow(max(0.0, dot(d, float2(-0.55, 0.83))), 3.0);
      orb = mix(orb, float3(1.0), clamp(spec * 0.85 * uRim + haze * 0.6, 0.0, 1.0));
      float edgeArg = (1.0 - r) / (0.01 + 1.2 * px);
      float edge = exp(-(edgeArg * edgeArg));
      orb *= 1.0 - 0.12 * edge;
    } else {
      orb = float3(0.04) + col * (1.0 + 0.1 * bend * uRim)
        + ring * key * uRim * (1.0 + 0.4 * level)
        + haze * float3(1.0, 1.02, 1.04);
      orb = grade(clamp(orb, 0.0, 1.0));
    }
    float inside = clamp((1.0 - rho) / px + 0.5, 0.0, 1.0) * appear;
    float3 rgb = orb * inside;
    float a = max(inside * mix(0.92, 1.0, uLight), max(max(rgb.r, rgb.g), rgb.b));
    return half4(rgb * uOpacity, a * uOpacity);
  } else {
    float span = 0.5 * res.x / minDim;
    float2 u = p * (0.78 / max(span, 1e-4)) + float2(0.0, -0.15);
    float fp = 0.78 / max(res.x, 1.0);
    float fade = sstep(0.82, 0.55, abs(u.x));
    float yDist = abs(fragCoord.y - uCenter.y) / max(uBoxHeight * 0.5, 1.0);
    float vFade = sstep(1.35, 0.82, yDist);
    float4 ls = lightSample(u, fp, 0.0, level);
    float3 L = ls.rgb * fade * vFade;
    float halo = ls.a;
    float3 col = grade(1.0 - exp(-L)) * appear;
    if (uLight > 0.5) {
      float3 c = lightInk(L, halo * fade * 0.6, float3(1.0));
      float a = clamp(1.0 - min(c.r, min(c.g, c.b)), 0.0, 1.0) * appear;
      return half4((c - (1.0 - a)) * appear * uOpacity, a * uOpacity);
    } else {
      float a = max(max(col.r, col.g), col.b);
      return half4(col * uOpacity, a * uOpacity);
    }
  }
}
"""

/**
 * Jetpack Compose port of the React Bits <Strands /> spectral ribbon visualizer.
 * Uses Android 13+ (API 33+) hardware AGSL RuntimeShader for pixel-accurate GLSL parity,
 * with a math-matched Compose Canvas fallback on older Android versions and test environments.
 */
@Composable
internal fun MioStrandsVisualizer(
    waveCenterPctProvider: () -> Float,
    strengthProvider: () -> Float,
    motionState: MioStrandsMotionState,
    voiceLevelProvider: () -> Float,
    frameTickProvider: () -> Float,
    modifier: Modifier = Modifier,
    preset: MioStrandsPreset = MioStrandsPreset(),
) {
    val density = LocalDensity.current
    val rolePalette = remember(preset.colors) { buildRolePalette(preset.colors) }

    val shaderHolder = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                val shader = RuntimeShader(STRANDS_AGSL_SHADER)
                shader to ShaderBrush(shader)
            }.getOrNull()
        } else {
            null
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        // Subscribe Canvas draw invalidation to the frame clock and live mic level.
        frameTickProvider()
        val liveVoice = voiceLevelProvider()
        val strength = strengthProvider().coerceIn(0f, 1f)
        if (strength <= 0.01f || size.width <= 2f || size.height <= 2f) return@Canvas

        val centerX = size.width * 0.5f
        val centerY = waveCenterPctProvider() * size.height
        val boxHeightPx = min(
            size.height * 0.46f,
            with(density) { 320.dp.toPx() },
        ).coerceAtLeast(120f)

        val pace = motionState.pace
        val clock = motionState.clock
        val sway = 0.75f + 0.45f * pace
        val motionX = (0.26f * sin(0.53f * clock) + 0.1f * sin(1.19f * clock + 1.3f)) * sway
        val motionY = 1f + (0.06f * sin(0.71f * clock) + 0.035f * sin(1.37f * clock + 0.4f)) * sway
        val motionZ = 0.06f * sin(0.41f * clock + 2f) * sway
        val activity = motionState.activity.coerceIn(0f, 1f)
        val intro = motionState.intro.coerceIn(0f, 1f)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shaderHolder != null) {
            val (shader, brush) = shaderHolder
            shader.setFloatUniform("uResolution", size.width, size.height)
            shader.setFloatUniform("uCenter", centerX, centerY)
            shader.setFloatUniform("uBoxHeight", boxHeightPx)
            shader.setFloatUniform("uMotion", motionX, motionY, motionZ)
            shader.setFloatUniform("uLevel", activity)
            shader.setFloatUniform("uColor0", rolePalette[0], rolePalette[1], rolePalette[2])
            shader.setFloatUniform("uColor1", rolePalette[3], rolePalette[4], rolePalette[5])
            shader.setFloatUniform("uColor2", rolePalette[6], rolePalette[7], rolePalette[8])
            shader.setFloatUniform("uColor3", rolePalette[9], rolePalette[10], rolePalette[11])
            shader.setFloatUniform("uColor4", rolePalette[12], rolePalette[13], rolePalette[14])
            shader.setFloatUniform("uColor5", rolePalette[15], rolePalette[16], rolePalette[17])
            shader.setFloatUniform("uColor6", rolePalette[18], rolePalette[19], rolePalette[20])
            shader.setFloatUniform("uCount", preset.count.coerceIn(1, 3).toFloat())
            shader.setFloatUniform("uAmplitude", preset.amplitude)
            shader.setFloatUniform("uWaviness", preset.waviness)
            shader.setFloatUniform("uThickness", preset.thickness)
            shader.setFloatUniform("uGlow", preset.glow)
            shader.setFloatUniform("uTaper", max(0.05f, preset.taper))
            shader.setFloatUniform("uSpread", preset.spread)
            shader.setFloatUniform("uHueShift", preset.hueShift)
            shader.setFloatUniform("uIntensity", preset.intensity)
            shader.setFloatUniform("uSaturation", preset.saturation)
            shader.setFloatUniform("uScale", max(0.05f, preset.scale))
            shader.setFloatUniform("uGlass", if (preset.glass) 1f else 0f)
            shader.setFloatUniform("uRadius", 0.42f * preset.glassSize)
            shader.setFloatUniform("uRefraction", preset.refraction)
            shader.setFloatUniform("uDispersion", preset.dispersion)
            shader.setFloatUniform("uRim", preset.rim)
            shader.setFloatUniform("uLean", 0f, 0f)
            shader.setFloatUniform("uIntro", intro)
            shader.setFloatUniform("uPulse", 0f)
            shader.setFloatUniform("uLight", if (preset.lightMode) 1f else 0f)
            shader.setFloatUniform("uOpacity", strength)

            val bandTop = (centerY - boxHeightPx * 0.72f).coerceAtLeast(0f)
            val bandBottom = (centerY + boxHeightPx * 0.72f).coerceAtMost(size.height)
            drawRect(
                brush = brush,
                topLeft = Offset(0f, bandTop),
                size = Size(size.width, (bandBottom - bandTop).coerceAtLeast(1f)),
            )
        } else {
            drawStrandsCanvasFallback(
                centerX = centerX,
                centerY = centerY,
                boxHeightPx = boxHeightPx,
                motionX = motionX,
                motionY = motionY,
                motionZ = motionZ,
                level = activity,
                voiceLevel = liveVoice.coerceIn(0f, 1f),
                opacity = strength * intro,
                preset = preset,
                rolePalette = rolePalette,
            )
        }
    }
}

private fun DrawScope.drawStrandsCanvasFallback(
    centerX: Float,
    centerY: Float,
    boxHeightPx: Float,
    motionX: Float,
    motionY: Float,
    motionZ: Float,
    level: Float,
    voiceLevel: Float,
    opacity: Float,
    preset: MioStrandsPreset,
    rolePalette: FloatArray,
) {
    val minDim = min(size.width, boxHeightPx).coerceAtLeast(1f)
    val span = 0.5f * size.width / minDim
    val worldToPx = (span / 0.78f) * minDim
    val originY = centerY - (-0.15f) * worldToPx

    val amp = if (level < 0.65f) {
        0.25f + 0.75f * smoothstepFallback(0f, 0.65f, level)
    } else {
        1.0f + 0.12f * ((level - 0.65f) / 0.35f)
    }
    val grow = ((amp - 0.25f) / 0.75f).coerceIn(0f, 1.25f) + voiceLevel * 0.15f
    val taper = max(0.05f, preset.taper)
    val k = preset.waviness

    fun roleColor(idx: Int, alpha: Float): Color {
        val r = rolePalette[idx * 3 + 0]
        val g = rolePalette[idx * 3 + 1]
        val b = rolePalette[idx * 3 + 2]
        return hueRotateColor(r, g, b, preset.hueShift * (2f * PI.toFloat()), alpha * opacity)
    }

    // Soft atmospheric glow behind the strands
    val glowRadius = worldToPx * 0.68f
    drawCircle(
        brush = Brush.radialGradient(
            0.0f to roleColor(3, 0.36f),
            0.45f to roleColor(5, 0.18f),
            1.0f to Color.Transparent,
            center = Offset(centerX, centerY),
            radius = glowRadius,
        ),
        radius = glowRadius,
        center = Offset(centerX, centerY),
    )

    val steps = 64
    val xRange = 0.78f
    val warmPath = Path()
    val coolPath = Path()
    val axisPath = Path()

    for (i in 0..steps) {
        val frac = i.toFloat() / steps
        val uX = -xRange + frac * (2f * xRange)
        val x = uX / max(0.05f, preset.scale)
        val ya = -0.2318f - 0.2394f * x + 0.2815f * preset.amplitude * x * x + 0.3368f * preset.amplitude * x * x * x
        val bx = 0.0437f + motionZ
        val bumpArg = (x - bx) / (0.6879f * taper)
        val bump = exp(-(bumpArg * bumpArg))
        val z = -0.12f + 0.5324f * preset.amplitude * grow * motionY * bump - 0.02f
        val hW = 0.02f + 0.03f * ln(1f + exp((z / 0.03f).coerceIn(-60f, 60f)))

        val cphi = cos(0.5f * PI.toFloat() + k * (x + 0.0664f) + motionX)
        val envArg = (x - 0.0634f) / 0.6873f
        val envC = (0.0886f + 0.3f * exp(-(envArg * envArg))) * preset.spread * grow
        val hC = -envC * tanh((cphi / 0.6f).toDouble()).toFloat()

        val px = centerX + uX * worldToPx
        val pyAxis = originY - ya * worldToPx
        val pyWarm = originY - (ya + hW * 0.72f) * worldToPx
        val pyCool = originY - (ya + hC * 0.78f) * worldToPx

        if (i == 0) {
            axisPath.moveTo(px, pyAxis)
            warmPath.moveTo(px, pyWarm)
            coolPath.moveTo(px, pyCool)
        } else {
            axisPath.lineTo(px, pyAxis)
            warmPath.lineTo(px, pyWarm)
            coolPath.lineTo(px, pyCool)
        }
    }

    val haloStroke = (18f * preset.thickness * preset.glow).dp.toPx()
    val midStroke = (7f * preset.thickness).dp.toPx()
    val coreStroke = (2.4f * preset.thickness).dp.toPx()

    drawPath(
        path = warmPath,
        color = roleColor(0, 0.26f),
        style = Stroke(width = haloStroke, cap = StrokeCap.Round),
        blendMode = BlendMode.Plus,
    )
    drawPath(
        path = coolPath,
        color = roleColor(6, 0.28f),
        style = Stroke(width = haloStroke, cap = StrokeCap.Round),
        blendMode = BlendMode.Plus,
    )
    drawPath(
        path = warmPath,
        color = roleColor(2, 0.78f),
        style = Stroke(width = midStroke, cap = StrokeCap.Round),
        blendMode = BlendMode.Plus,
    )
    drawPath(
        path = coolPath,
        color = roleColor(4, 0.78f),
        style = Stroke(width = midStroke, cap = StrokeCap.Round),
        blendMode = BlendMode.Plus,
    )
    drawPath(
        path = axisPath,
        color = Color.White.copy(alpha = (0.72f * opacity).coerceIn(0f, 1f)),
        style = Stroke(width = coreStroke, cap = StrokeCap.Round),
        blendMode = BlendMode.Plus,
    )
}

private fun smoothstepFallback(a: Float, b: Float, x: Float): Float {
    val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private fun hueRotateColor(r: Float, g: Float, b: Float, angleRad: Float, alpha: Float): Color {
    val y = 0.299f * r + 0.587f * g + 0.114f * b
    val i = 0.596f * r - 0.274f * g - 0.322f * b
    val q = 0.211f * r - 0.523f * g + 0.312f * b
    val ca = cos(angleRad)
    val sa = sin(angleRad)
    val ri = i * ca - q * sa
    val rq = i * sa + q * ca
    val rr = (y + 0.956f * ri + 0.621f * rq).coerceIn(0f, 1f)
    val rg = (y - 0.272f * ri - 0.647f * rq).coerceIn(0f, 1f)
    val rb = (y - 1.106f * ri + 1.703f * rq).coerceIn(0f, 1f)
    return Color(rr, rg, rb, alpha.coerceIn(0f, 1f))
}
