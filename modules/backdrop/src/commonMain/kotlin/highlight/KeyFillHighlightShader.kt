package top.ltfan.m3x.backdrop.highlight

import org.intellij.lang.annotations.Language
import top.ltfan.m3x.backdrop.AngleShader
import top.ltfan.m3x.backdrop.internal.BoundaryGeometry

/** CASDF sharp key/fill masks with the SAM2 vibrant color-matrix transfer. */
@Language("AGSL")
internal fun keyFillHighlightTileShader(
    boundary: BoundaryGeometry,
    segmentCapacity: Int,
    segmentGroupSize: Int,
    certifiedNormalsOnly: Boolean,
    useSdf: Boolean,
    usesSdfValidityMask: Boolean,
    exclusionCount: Int,
    includeDiffuse: Boolean,
): String {
    val geometryShaderFunctions =
        boundary.shaderFunctions(segmentCapacity, segmentGroupSize, certifiedNormalsOnly)
    val nearestFieldShader =
        when {
            useSdf -> "float3 sampled = sampleSdfNearest(p).xyz;"
            boundary.isAnalytic -> AnalyticNearestFieldShader
            else -> PathNearestFieldShader
        }
    return """
$geometryShaderFunctions
${if (useSdf) sdfGeometryShader(usesSdfValidityMask) else ""}
$GlassColorSpaceShader
${keyFillShaderFunctions(exclusionCount, includeDiffuse)}
uniform shader destination;
uniform float4 tileBounds;
half4 main(float2 coord) {
  float2 p = coord - origin;
  if (p.x < tileBounds.x || p.y < tileBounds.y ||
      p.x >= tileBounds.z || p.y >= tileBounds.w) return destination.eval(coord);
  $nearestFieldShader
  float signedDistance = containsPoint(p) ? -sampled.x : sampled.x;
  float3 field = float3(signedDistance, sampled.yz);
  return half4(applyKeyFill(float4(destination.eval(coord)), field));
}
"""
}

@Language("AGSL")
private const val AnalyticNearestFieldShader =
    """
    float2 closest;
    float3 sampled = nearestBoundaryWithPosition(p, closest);
    """
        .trimIndent()

@Language("AGSL")
private const val PathNearestFieldShader =
    """
    float2 closest;
    float3 sampled = nearestBoundaryWithPosition(p, maximumBandWidth, closest);
    """
        .trimIndent()

@Language("AGSL")
internal fun keyFillShaderFunctions(exclusionCount: Int, includeDiffuse: Boolean): String =
    """
$AngleShader
uniform float4 vibrantRow0;
uniform float4 vibrantRow1;
uniform float4 vibrantRow2;
uniform float4 vibrantRow3;
uniform float4 vibrantBias;
uniform float2 vibrantClamp;
layout(color) uniform half4 highlightColor;
uniform float2 direction;
uniform float maximumBandWidth;
uniform float height;
uniform float curvature;
uniform float opacity;
${highlightExclusionShader(exclusionCount)}
float highlightStrip(float depth, float stripHeight, float aa, float curve) {
  float u = clamp(depth / max(stripHeight, 0.000001), 0.0, 1.0);
  float profile = mix(u < 1.0 ? 1.0 : 0.0, 1.0 - u, curve);
  return profile * clamp(depth / aa + 0.5, 0.0, 1.0)
    * clamp((stripHeight - depth) / aa + 0.5, 0.0, 1.0);
}
float angularMask(float alignment, float threshold) {
  return clamp((alignment - threshold) / max(1.0 - threshold, 0.000001), 0.0, 1.0);
}
float biasMask(float coverage, float bias) {
  return coverage / max(1.0 + bias * (1.0 - coverage), 0.000001);
}
float4 vibrantOver(float4 base, float mask) {
  if (mask <= 0.000001) return base;
  float4 inputColor = float4(float3(base.rgb) / max(float(base.a), 0.000001), float(base.a));
  inputColor.rgb = glassToGamma(inputColor.rgb);
  // Sharp and diffuse coverage can sum above one. Keep extended light out of
  // the negative destination term when extrapolating the SDR matrix.
  float3 excess = max(inputColor.rgb - 1.0, float3(0.0));
  inputColor.rgb -= excess;
  float4 transformed = float4(
    dot(vibrantRow0, inputColor),
    dot(vibrantRow1, inputColor),
    dot(vibrantRow2, inputColor),
    dot(vibrantRow3, inputColor)
  ) + vibrantBias;
  float matrixAlpha = clamp(transformed.a, 0.0, 1.0);
  float4 source = float4(transformed.rgb * matrixAlpha, matrixAlpha) * mask;
  if (vibrantClamp.x > 0.0) {
    float3 straight = source.rgb / max(source.a, 0.000001);
    if (vibrantClamp.y > 0.0) {
      float maximum = max(max(straight.r, straight.g), straight.b);
      if (maximum > vibrantClamp.x) straight *= vibrantClamp.x / maximum;
    } else {
      straight = clamp(straight, float3(-0.75), float3(vibrantClamp.x));
    }
    source.rgb = straight * source.a;
  }
  source.rgb *= glassToGamma(highlightColor.rgb);
  float alpha = min(source.a + base.a * (1.0 - source.a), 1.0);
  float3 rgb = source.rgb + inputColor.rgb * base.a * (1.0 - source.a);
  return float4(glassFromGamma(rgb / max(alpha, .000001) + excess) * alpha, alpha);
}
float4 applyKeyFill(float4 base, float3 field) {
  float depth = -field.x;
  if (height <= 0.0 || depth < -1.0 || depth >= maximumBandWidth + 1.0) return base;
  if (exclusionWeight(field.yz) == 0.0) return base;
  float normalLength = length(field.yz);
  float2 normal = normalLength > 0.000001 ? field.yz / normalLength : direction;
  float aa = max(abs(normal.x) + abs(normal.y), 0.0001);
  float alignment = dot(normal, direction);
  float spread = cos(1.3962634015954636);
  float sharp = highlightStrip(depth, height, aa, curvature);
  float key = sharp * angularMask(alignment, spread);
  float fill = sharp * angularMask(-alignment, spread);
  ${if (includeDiffuse) DiffuseCoverageShader else "float coverage = key + fill;"}
  return vibrantOver(base, coverage * opacity * float(highlightColor.a));
}
"""

@Language("AGSL")
private const val DiffuseCoverageShader =
    """
    float diffuseSpread = cos(1.3962634015954636 * 0.65);
    float diffuse = highlightStrip(depth, height * 8.0, aa, 1.0);
    float diffuseKey = diffuse * angularMask(alignment, diffuseSpread);
    float diffuseFill = diffuse * angularMask(-alignment, diffuseSpread);
    float coverage = key + fill
      + biasMask(diffuseKey, 11.333333333333334)
      + biasMask(diffuseFill, 11.333333333333334);
    """
        .trimIndent()
