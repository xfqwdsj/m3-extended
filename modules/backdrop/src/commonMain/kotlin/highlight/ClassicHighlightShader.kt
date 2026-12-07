package top.ltfan.m3x.backdrop.highlight

import org.intellij.lang.annotations.Language
import top.ltfan.m3x.backdrop.AngleShader
import top.ltfan.m3x.backdrop.StationaryXBezierParameterShader
import top.ltfan.m3x.backdrop.angleProfileShader
import top.ltfan.m3x.backdrop.backdropCurveShader
import top.ltfan.m3x.backdrop.internal.BoundaryGeometry

internal data class ClassicHighlightShader(
    val widthCapacity: Int?,
    val strengthCapacity: Int?,
    val hasEnvironment: Boolean,
)

@Language("AGSL")
internal fun classicHighlightTileShader(
    boundary: BoundaryGeometry,
    segmentCapacity: Int,
    segmentGroupSize: Int,
    certifiedNormalsOnly: Boolean,
    useSdf: Boolean,
    usesSdfValidityMask: Boolean,
    exclusionCount: Int,
    classic: ClassicHighlightShader,
): String {
    val geometryShaderFunctions =
        if (useSdf) "uniform float2 origin;" + sdfGeometryShader(usesSdfValidityMask)
        else boundary.shaderFunctions(segmentCapacity, segmentGroupSize, certifiedNormalsOnly)
    val nearestBoundaryShader =
        when {
            useSdf -> "sampleSdfNearest(p)"
            boundary.isAnalytic -> "float4(nearestBoundaryWithPosition(p, closest), 1.0)"
            else -> "float4(nearestBoundaryWithPosition(p, maximumBandWidth + 0.5, closest), 1.0)"
        }
    val widthResponseShader =
        classicChannelValueShader(classic.widthCapacity, "Width", "mix(0.6, 1.0, incidence)")
    val strengthResponseShader =
        classicChannelValueShader(classic.strengthCapacity, "Strength", "mix(0.35, 1.0, incidence)")
    val usesIncidence = classic.widthCapacity == null || classic.strengthCapacity == null
    val usesAngle = (classic.widthCapacity ?: 0) > 0 || (classic.strengthCapacity ?: 0) > 0
    return """
$geometryShaderFunctions
${backdropCurveShader(ClassicParameterShader)}
$AngleShader
${highlightExclusionShader(exclusionCount)}
${classicChannelUniformsShader(classic.widthCapacity, "Width")}
${classicChannelUniformsShader(classic.strengthCapacity, "Strength")}
uniform float4 tileBounds;
uniform float width;
uniform float maximumBandWidth;
uniform float colorGain;
layout(color) uniform half4 fixedColor;
${if (usesIncidence) "uniform float2 directionVector;" else ""}
${if (classic.hasEnvironment) "uniform shader destination; uniform float environmentGain;" else ""}
half4 main(float2 coord) {
  float2 p = coord - origin;
  if (p.x < tileBounds.x || p.y < tileBounds.y ||
      p.x >= tileBounds.z || p.y >= tileBounds.w) return half4(0.0);
  float2 closest;
  float4 sample = $nearestBoundaryShader;
  if (sample.w < 0.5 || sample.x >= maximumBandWidth + 0.5) return half4(0.0);
  float2 normal = sample.yz;
  if (exclusionWeight(normal) == 0.0) return half4(0.0);
  ${if (usesAngle) "float angle = angleFromNormal(normal);" else ""}
  ${if (usesIncidence) "float incidence = backdropCurve(abs(dot(normal, directionVector)), float4(0.6, 0.0, 1.0, 0.2));" else ""}
  float bandWidth = width * $widthResponseShader;
  if (bandWidth <= 0.0 || sample.x >= bandWidth) return half4(0.0);
  float fade = 1.0 - smoothstep(0.0, max(bandWidth, 0.0001), sample.x);
  float3 light = toLinearSrgb(fixedColor.rgb) * (fixedColor.a * colorGain * $strengthResponseShader);
  ${if (classic.hasEnvironment) ClassicEnvironmentOutputShader else ClassicFixedOutputShader}
}
"""
}

@Language("AGSL")
private fun classicChannelUniformsShader(capacity: Int?, suffix: String): String =
    when (capacity) {
        null -> ""
        0 -> "uniform float constant$suffix;"
        else -> angleProfileShader(capacity, suffix)
    }

@Language("AGSL")
private fun classicChannelValueShader(
    capacity: Int?,
    suffix: String,
    @Language("AGSL") fallbackShader: String,
): String =
    when (capacity) {
        null -> fallbackShader
        0 -> "constant$suffix"
        else -> "angleProfileValue$suffix(angle)"
    }

@Language("AGSL")
private const val ClassicEnvironmentOutputShader =
    """
half4 environment = destination.eval(coord);
float alpha = max(0.0, float(environment.a));
if (alpha > 0.0) light += toLinearSrgb(float3(environment.rgb) / alpha) * environmentGain;
return half4(fromLinearSrgb(light) * fade, fade);
"""

@Language("AGSL")
private const val ClassicFixedOutputShader =
    """
light *= fade;
float peak = max(light.r, max(light.g, light.b));
if (!(peak > 0.0)) return half4(0.0);
float alpha = min(peak, 1.0);
return half4(fromLinearSrgb(light / max(alpha, 0.000001)) * alpha, half(alpha));
"""

@Language("AGSL")
private const val ClassicParameterShader =
    """
$StationaryXBezierParameterShader
if (abs(controls.x - 0.333333333) < 0.0000001 &&
    abs(controls.z - 0.666666667) < 0.0000001) return x;
float low = 0.0;
float high = 1.0;
float t = x;
for (int i = 0; i < 8; ++i) {
  float error = backdropCurveAxis(t, controls.x, controls.z) - x;
  float inverse = 1.0 - t;
  float derivative = 3.0 * inverse * inverse * controls.x
    + 6.0 * inverse * t * (controls.z - controls.x)
    + 3.0 * t * t * (1.0 - controls.z);
  if (derivative > 0.01 && abs(error) < 0.0000001) return t;
  if (error < 0.0) low = t; else high = t;
  float next = derivative > 0.01 ? t - error / derivative : (low + high) * 0.5;
  t = next > low && next < high ? next : (low + high) * 0.5;
}
for (int i = 0; i < 16; ++i) {
  t = (low + high) * 0.5;
  if (backdropCurveAxis(t, controls.x, controls.z) < x) low = t; else high = t;
}
return t;
"""
