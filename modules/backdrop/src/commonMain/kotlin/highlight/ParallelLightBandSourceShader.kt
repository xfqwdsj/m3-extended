package top.ltfan.m3x.backdrop.highlight

import org.intellij.lang.annotations.Language
import top.ltfan.m3x.backdrop.internal.BoundaryGeometry

/**
 * Prepares an exterior-source light band with at least ceil(3 * bandRadius + 4) integration slots.
 */
@Language("AGSL")
internal fun parallelLightBandSourceShader(
    boundary: BoundaryGeometry,
    segmentCapacity: Int = boundary.segmentCount,
    segmentGroupSize: Int = 0,
    certifiedNormalsOnly: Boolean = false,
    sampleCapacity: Int,
    cullEnabled: Boolean,
): String {
    require(sampleCapacity in 1..4096)
    val geometryShaderFunctions =
        boundary.shaderFunctions(segmentCapacity, segmentGroupSize, certifiedNormalsOnly)
    val nearestBoundaryShader =
        if (boundary.isAnalytic) "nearestBoundaryWithPosition(p, closest)"
        else "nearestBoundaryWithPosition(p, 3.402823466e+38, closest)"
    return """
$geometryShaderFunctions
uniform shader environment;
uniform float2 sourceOrigin;
uniform float4 sourceBounds;
uniform float4 outputBounds;
uniform float bandRadius;
${if (cullEnabled) "uniform float maximumSampleDistance;" else ""}
layout(color) uniform float4 srgbMidGray;
$HighlightColorSpaceShader
float4 decodeBandTexel(float4 texel, bool untagged) {
  if (texel.a <= 0.0) return float4(0.0);
  return float4(max(decodeHighlightColor(texel.rgb / texel.a, untagged), float3(0.0)) * texel.a, texel.a);
}
float4 bandSourceTexel(float2 source, bool untagged) {
  if (source.x < sourceBounds.x || source.y < sourceBounds.y ||
      source.x >= sourceBounds.z || source.y >= sourceBounds.w) return float4(0.0);
  return decodeBandTexel(float4(environment.eval(source)), untagged);
}
float4 bandCellColor(float2 source, float2 lower, float4 a, float4 b, float4 c, float4 d) {
  float2 fraction = clamp(source - lower, 0.0, 1.0);
  return mix(mix(a, b, fraction.x), mix(c, d, fraction.x), fraction.y);
}
half4 main(float2 coord) {
  if (bandRadius <= 0.0 ||
      coord.x < outputBounds.x || coord.y < outputBounds.y ||
      coord.x >= outputBounds.z || coord.y >= outputBounds.w) return half4(0.0);
  float2 p = coord - origin;
  float2 closest;
  float3 nearest = $nearestBoundaryShader;
  ${if (cullEnabled) "if (nearest.x > maximumSampleDistance) return half4(0.0);" else ""}
  float2 outward = nearest.yz;
  float2 sourceStart = closest + sourceOrigin;
  bool untagged = toLinearSrgb(srgbMidGray.rgb).r > 0.4;
  float4 sum = float4(0.0);
  float start = 0.0;
  for (int i = 0; i < $sampleCapacity; ++i) {
    if (start >= bandRadius) break;
    float2 source = sourceStart + outward * start;
    float2 cell = floor(source - 0.5);
    float2 fraction = source - (cell + 0.5);
    if (outward.x < 0.0 && fraction.x <= 0.000001) cell.x -= 1.0;
    if (outward.y < 0.0 && fraction.y <= 0.000001) cell.y -= 1.0;
    float2 lower = cell + 0.5;
    float end = min(bandRadius, start + 1.0);
    if (abs(outward.x) > 0.000001) {
      float nextX = (lower.x + (outward.x > 0.0 ? 1.0 : 0.0) - sourceStart.x) / outward.x;
      if (nextX <= start + 0.000001) nextX += 1.0 / abs(outward.x);
      end = min(end, nextX);
    }
    if (abs(outward.y) > 0.000001) {
      float nextY = (lower.y + (outward.y > 0.0 ? 1.0 : 0.0) - sourceStart.y) / outward.y;
      if (nextY <= start + 0.000001) nextY += 1.0 / abs(outward.y);
      end = min(end, nextY);
    }
    float4 a = bandSourceTexel(lower, untagged);
    float4 b = bandSourceTexel(lower + float2(1.0, 0.0), untagged);
    float4 c = bandSourceTexel(lower + float2(0.0, 1.0), untagged);
    float4 d = bandSourceTexel(lower + 1.0, untagged);
    float midpoint = (start + end) * 0.5;
    float halfLength = (end - start) * 0.5;
    // Three Gauss nodes exactly integrate the quadratic kernel times the bilinear source cell.
    float3 positions = midpoint + halfLength * float3(-0.774596669, 0.0, 0.774596669);
    float3 radial = max(1.0 - positions / bandRadius, 0.0);
    float3 weights = radial * radial * float3(0.555555556, 0.888888889, 0.555555556);
    sum += halfLength * (
        bandCellColor(sourceStart + outward * positions.x, lower, a, b, c, d) * weights.x +
        bandCellColor(sourceStart + outward * positions.y, lower, a, b, c, d) * weights.y +
        bandCellColor(sourceStart + outward * positions.z, lower, a, b, c, d) * weights.z);
    start = end;
  }
  return encodeBevel(max(sum, float4(0.0)) / (bandRadius / 3.0), untagged);
}
"""
}
