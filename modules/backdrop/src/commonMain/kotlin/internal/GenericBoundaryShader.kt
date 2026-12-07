package top.ltfan.m3x.backdrop.internal

import org.intellij.lang.annotations.Language

/**
 * Shared path-boundary distance and outward-normal functions for highlight passes.
 * [segmentCapacity] fixes array storage. Callers bind `activeSegmentCount` in `0..segmentCapacity`
 * to select the leading valid segments before querying the generated functions.
 *
 * [certifiedNormalsOnly] requires every nondegenerate segment and every queried tile coordinate to
 * be covered by the retained normal certificates.
 */
@Language("AGSL")
internal fun genericBoundaryShaderFunctions(
    segmentCount: Int,
    segmentCapacity: Int = segmentCount,
    segmentGroupSize: Int = 0,
    certifiedNormalsOnly: Boolean = false,
): String {
    require(segmentCount > 0)
    require(segmentCapacity >= segmentCount)
    require(
        segmentGroupSize == 0 || (segmentGroupSize > 0 && segmentCapacity % segmentGroupSize == 0),
    )
    val groupBoundsUniformShader =
        if (segmentGroupSize == 0) ""
        else "uniform float4 segmentGroupBounds[${segmentCapacity / segmentGroupSize}];"
    val segmentIndexShader =
        if (segmentGroupSize == 0) "i" else "group * $segmentGroupSize + member"
    val searchStartShader =
        if (segmentGroupSize == 0) {
            segmentSearchStartShader(segmentCapacity)
        } else {
            groupSearchStartShader(segmentCapacity, segmentGroupSize)
        }
    val searchEndShader = if (segmentGroupSize == 0) "}" else "}}}"
    val containmentStartShader =
        if (segmentGroupSize == 0) {
            """
for (int i = 0; i < $segmentCapacity; ++i) {
  if (i >= activeSegmentCount) break;
  if (enabled) {
"""
        } else {
            """
for (int group = 0; group < ${segmentCapacity / segmentGroupSize}; ++group) {
  if (group * $segmentGroupSize >= activeSegmentCount) break;
  float4 bounds = segmentGroupBounds[group];
  if (enabled && p.y >= bounds.y && p.y <= bounds.w) {
    for (int member = 0; member < $segmentGroupSize; ++member) {
      if (group * $segmentGroupSize + member >= activeSegmentCount) break;
"""
        }
    val containmentEndShader = if (segmentGroupSize == 0) "}}" else searchEndShader
    val segmentsUniformShader = "uniform float4 segments[$segmentCapacity];"
    val normalSignsUniformShader = "uniform float segmentNormalSigns[$segmentCapacity];"
    val classifyNormalShader =
        if (certifiedNormalsOnly) "outward *= bestNormalSign;" else ClassifyNormalShader
    return genericBoundaryShaderSource(
        segmentsUniformShader,
        normalSignsUniformShader,
        groupBoundsUniformShader,
        searchStartShader,
        segmentIndexShader,
        searchEndShader,
        containmentStartShader,
        containmentEndShader,
        classifyNormalShader,
    )
}

@Language("AGSL")
private fun segmentSearchStartShader(segmentCapacity: Int): String =
    """
for (int i = 0; i < $segmentCapacity; ++i) {
  if (i >= activeSegmentCount) break;
"""

@Language("AGSL")
private fun groupSearchStartShader(segmentCapacity: Int, segmentGroupSize: Int): String =
    """
for (int group = 0; group < ${segmentCapacity / segmentGroupSize}; ++group) {
  if (group * $segmentGroupSize >= activeSegmentCount) break;
  float4 bounds = segmentGroupBounds[group];
  float2 groupLower = max(bounds.xy - p, p - bounds.zw);
  if (max(groupLower.x, groupLower.y) <= min(selectedDistance, searchDistance) + tolerance * 2.0) {
    for (int member = 0; member < $segmentGroupSize; ++member) {
      if (group * $segmentGroupSize + member >= activeSegmentCount) break;
"""

@Language("AGSL")
private const val ClassifyNormalShader =
    """
bool certified = bestNormalSign != 0.0 && abs(p.x) <= geometryScale && abs(p.y) <= geometryScale;
float probeDistance = max(0.0001, tolerance * 4.0);
bool inward = containsPoint(closest + outward * probeDistance, !certified && selectedDistance < maximumDistance);
outward *= certified ? bestNormalSign : (inward ? -1.0 : 1.0);
"""

@Language("AGSL")
private fun genericBoundaryShaderSource(
    @Language("AGSL") segmentsUniformShader: String,
    @Language("AGSL") normalSignsUniformShader: String,
    @Language("AGSL") groupBoundsUniformShader: String,
    @Language("AGSL") searchStartShader: String,
    @Language("AGSL") segmentIndexShader: String,
    @Language("AGSL") searchEndShader: String,
    @Language("AGSL") containmentStartShader: String,
    @Language("AGSL") containmentEndShader: String,
    @Language("AGSL") classifyNormalShader: String,
): String =
    """
uniform float2 origin;
uniform float geometryScale;
uniform int activeSegmentCount;
$segmentsUniformShader
$normalSignsUniformShader
$groupBoundsUniformShader
bool containsPoint(float2 p, bool enabled) {
  bool inside = false;
  $containmentStartShader
    float4 segment = segments[$segmentIndexShader];
    float2 a = segment.xy;
    float2 b = segment.zw;
    bool crosses = (a.y > p.y) != (b.y > p.y);
    if (crosses && p.x < a.x + (p.y - a.y) * (b.x - a.x) / (b.y - a.y)) inside = !inside;
  $containmentEndShader
  return inside;
}
bool containsPoint(float2 p) {
  return containsPoint(p, true);
}
// Nearest positions and normals are valid only below maximumDistance. The visible-band caller
// leaves coordinate-tolerance room before this limit, preserving the nearest-candidate tie order.
float3 nearestBoundaryWithPosition(float2 p, float maximumDistance, out float2 closest) {
  float selectedDistance = 3.402823466e+38;
  float2 bestDelta = float2(0.0);
  float2 bestTangent = float2(1.0, 0.0);
  float bestNormalSign = 0.0;
  bool hasBest = false;
  float coordinateScale = max(geometryScale, max(abs(p.x), abs(p.y)));
  float tolerance = 9.5367432e-7 * coordinateScale;
  // Successive near-ties can carry an earlier choice through the ordered scan.
  float searchDistance = maximumDistance + tolerance * float(activeSegmentCount);
  $searchStartShader
    float4 segment = segments[$segmentIndexShader];
    float2 a = segment.xy;
    float2 b = segment.zw;
    float2 lower = max(min(a, b) - p, p - max(a, b));
    if (max(lower.x, lower.y) <= min(selectedDistance, searchDistance) + tolerance * 2.0) {
      float2 ab = b - a;
      float denominator = dot(ab, ab);
      if (denominator > 0.0) {
        float t = clamp(dot(p - a, ab) / denominator, 0.0, 1.0);
        float2 delta = a + t * ab - p;
        float distance = length(delta);
        if (!hasBest || distance < selectedDistance - tolerance) {
          selectedDistance = distance;
          bestDelta = delta;
          bestTangent = ab;
          bestNormalSign = segmentNormalSigns[$segmentIndexShader];
          hasBest = true;
        }
      }
    }
  $searchEndShader
  closest = p + bestDelta;
  float tangentLength = length(bestTangent);
  float2 outward = tangentLength > 0.0 ? float2(bestTangent.y, -bestTangent.x) / tangentLength : float2(0.0, -1.0);
  $classifyNormalShader
  return float3(selectedDistance, outward);
}
float3 nearestBoundaryWithPosition(float2 p, out float2 closest) {
  return nearestBoundaryWithPosition(p, 3.402823466e+38, closest);
}
float3 nearestBoundary(float2 p) {
  float2 closest;
  return nearestBoundaryWithPosition(p, closest);
}
"""
