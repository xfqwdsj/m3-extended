package top.ltfan.m3x.backdrop.internal

import org.intellij.lang.annotations.Language

internal enum class SegmentStorage {
    Uniforms,
    Texture,
    Paged,
}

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
    storage: SegmentStorage = SegmentStorage.Uniforms,
): String {
    require(segmentCount > 0)
    require(segmentCapacity >= segmentCount)
    require(
        segmentGroupSize == 0 || (segmentGroupSize > 0 && segmentCapacity % segmentGroupSize == 0),
    )
    val paged = storage == SegmentStorage.Paged
    val textured = storage != SegmentStorage.Uniforms
    if (textured) require(segmentGroupSize > 0 && segmentGroupSize % 4 == 0)
    val groups = if (segmentGroupSize == 0) 0 else segmentCapacity / segmentGroupSize
    val rowShader = if (paged) "page * 2.0" else "0.0"
    val activeShader =
        if (paged) "(activeSegmentCount - int(page) * $segmentCapacity)" else "activeSegmentCount"
    val groupBoundsUniformShader =
        if (groups == 0 || paged) "" else "uniform float4 segmentGroupBounds[$groups];"
    val boundsShader =
        if (paged) "segmentAt($segmentCapacity + group, $rowShader)"
        else "segmentGroupBounds[group]"
    val indexShader = if (segmentGroupSize == 0) "i" else "group * $segmentGroupSize + member"
    val segmentShader =
        if (textured) "segmentAt($indexShader, $rowShader)" else "segments[$indexShader]"
    val signShader =
        when (storage) {
            SegmentStorage.Uniforms -> "segmentNormalSigns[$indexShader]"
            SegmentStorage.Texture ->
                "segmentNormalSigns[($indexShader) / 4][member - (member / 4) * 4]"
            SegmentStorage.Paged ->
                "float4(segData.eval(float2(${segmentCapacity + groups}.5 + float(($indexShader) / 4), $rowShader + 1.5)))[member - (member / 4) * 4]"
        }
    val segmentsUniformShader =
        if (textured) SegmentTextureShader else "uniform float4 segments[$segmentCapacity];"
    val normalSignsUniformShader =
        when (storage) {
            SegmentStorage.Uniforms -> "uniform float segmentNormalSigns[$segmentCapacity];"
            SegmentStorage.Texture -> "uniform float4 segmentNormalSigns[${segmentCapacity / 4}];"
            SegmentStorage.Paged -> ""
        }
    val pointParametersShader = if (paged) "float page, float2 p" else "float2 p"
    val pointArgumentsShader = if (paged) "page, p" else "p"
    val classifyNormalShader =
        if (certifiedNormalsOnly) "outward *= bestNormalSign;" else classifyNormalShader(paged)
    val searchStartShader =
        if (groups == 0) {
            """
for (int i = 0; i < $segmentCapacity; ++i) {
  if (i >= activeSegmentCount) break;
"""
        } else {
            """
for (int group = 0; group < $groups; ++group) {
  float4 bounds = $boundsShader;
  float2 groupLower = max(bounds.xy - p, p - bounds.zw);
  if (group * $segmentGroupSize < $activeShader &&
      max(groupLower.x, groupLower.y) <= min(selectedDistance, searchDistance) + tolerance * 2.0) {
    for (int member = 0; member < $segmentGroupSize; ++member) {
      if (group * $segmentGroupSize + member < $activeShader) {
"""
        }
    val searchEndShader = if (groups == 0) "}" else "}}}}"
    val containmentStartShader =
        if (groups == 0) {
            """
for (int i = 0; i < $segmentCapacity; ++i) {
  if (i >= activeSegmentCount) break;
  if (enabled) {
"""
        } else {
            """
for (int group = 0; group < $groups; ++group) {
  float4 bounds = $boundsShader;
  if (group * $segmentGroupSize < $activeShader && enabled && p.y >= bounds.y && p.y <= bounds.w) {
    for (int member = 0; member < $segmentGroupSize; ++member) {
      if (group * $segmentGroupSize + member < $activeShader) {
"""
        }
    val containmentEndShader = if (groups == 0) "}}" else searchEndShader
    return """
uniform float2 origin;
uniform float geometryScale;
uniform int activeSegmentCount;
$segmentsUniformShader
$normalSignsUniformShader
$groupBoundsUniformShader
bool containsPoint($pointParametersShader, bool enabled) {
  bool inside = false;
  $containmentStartShader
    float4 segment = $segmentShader;
    float2 a = segment.xy;
    float2 b = segment.zw;
    bool crosses = (a.y > p.y) != (b.y > p.y);
    if (crosses && p.x < a.x + (p.y - a.y) * (b.x - a.x) / (b.y - a.y)) inside = !inside;
  $containmentEndShader
  return inside;
}
bool containsPoint($pointParametersShader) {
  return containsPoint($pointArgumentsShader, true);
}
// Nearest positions and normals are valid only below maximumDistance. The visible-band caller
// leaves coordinate-tolerance room before this limit, preserving the nearest-candidate tie order.
float3 nearestBoundaryWithPosition(
  $pointParametersShader,
  float maximumDistance,
  float normalBlendWidth,
  out float2 closest
) {
  float selectedDistance = 3.402823466e+38;
  float2 bestDelta = float2(0.0);
  float2 bestTangent = float2(1.0, 0.0);
  float bestNormalSign = 0.0;
  float secondDistance = 3.402823466e+38;
  bool hasBest = false;
  bool hasSecond = false;
  float coordinateScale = max(geometryScale, max(abs(p.x), abs(p.y)));
  float tolerance = 9.5367432e-7 * coordinateScale;
  // Successive near-ties can carry an earlier choice through the ordered scan.
  float searchDistance = maximumDistance + tolerance * float(activeSegmentCount);
  $searchStartShader
    float4 segment = $segmentShader;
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
          if (hasBest) {
            secondDistance = selectedDistance;
            hasSecond = true;
          }
          selectedDistance = distance;
          bestDelta = delta;
          bestTangent = ab;
          bestNormalSign = $signShader;
          hasBest = true;
        } else if (!hasSecond || distance < secondDistance) {
          secondDistance = distance;
          hasSecond = true;
        }
      }
    }
  $searchEndShader
  closest = p + bestDelta;
  float tangentLength = length(bestTangent);
  float2 outward = tangentLength > 0.0 ? float2(bestTangent.y, -bestTangent.x) / tangentLength : float2(0.0, -1.0);
  $classifyNormalShader
  if (normalBlendWidth > 0.0 && hasSecond &&
      secondDistance - selectedDistance < normalBlendWidth) {
    float2 weighted = float2(0.0);
    float totalWeight = 0.0;
    $searchStartShader
      float4 segment = $segmentShader;
      float2 a = segment.xy;
      float2 b = segment.zw;
      float2 ab = b - a;
      float denominator = dot(ab, ab);
      if (denominator > 0.0) {
        float t = clamp(dot(p - a, ab) / denominator, 0.0, 1.0);
        float distance = length(a + t * ab - p);
        float weight = clamp(1.0 - (distance - selectedDistance) / normalBlendWidth, 0.0, 1.0);
        weight = weight * weight * (3.0 - 2.0 * weight);
        float candidateLength = length(ab);
        if (weight > 0.0 && candidateLength > 0.0) {
          float candidateSign = $signShader;
          float2 candidate = float2(ab.y, -ab.x) / candidateLength;
          candidate *= candidateSign != 0.0 ? candidateSign : sign(dot(candidate, outward));
          weighted += candidate * weight;
          totalWeight += weight;
        }
      }
    $searchEndShader
    if (totalWeight > 0.0) outward = weighted / totalWeight;
  }
  return float3(selectedDistance, outward);
}
float3 nearestBoundaryWithPosition($pointParametersShader, float maximumDistance, out float2 closest) {
  return nearestBoundaryWithPosition($pointArgumentsShader, maximumDistance, 0.0, closest);
}
float3 nearestBoundaryWithPosition($pointParametersShader, out float2 closest) {
  return nearestBoundaryWithPosition($pointArgumentsShader, 3.402823466e+38, closest);
}
float3 nearestBoundary($pointParametersShader) {
  float2 closest;
  return nearestBoundaryWithPosition($pointArgumentsShader, closest);
}
"""
}

@Language("AGSL")
private const val SegmentTextureShader =
    """
    uniform shader segData;
    uniform float segmentScale;
    float4 segmentAt(int index, float row) {
      float x = float(index) + .5;
      return (float4(segData.eval(float2(x, row + .5))) + float4(segData.eval(float2(x, row + 1.5)))) * segmentScale;
    }
    """
        .trimIndent()

@Language("AGSL")
private fun classifyNormalShader(paged: Boolean): String {
    val probeShader =
        if (paged) "page, closest + outward * probeDistance"
        else "closest + outward * probeDistance"
    return """
bool certified = bestNormalSign != 0.0 && abs(p.x) <= geometryScale && abs(p.y) <= geometryScale;
float probeDistance = max(0.0001, tolerance * 4.0);
bool inward = containsPoint($probeShader, !certified && selectedDistance < maximumDistance);
outward *= certified ? bestNormalSign : (inward ? -1.0 : 1.0);
"""
}
