package top.ltfan.m3x.backdrop.internal

import org.intellij.lang.annotations.Language

/**
 * Supporting-line distance for the interior of one convex closed contour, with finite-segment
 * search outside it. Callers bind `activeSegmentCount`, `segments`, `segmentNormalSigns`, and
 * `supportLines` in matching order.
 */
@Language("AGSL")
internal fun convexBoundaryShaderFunctions(
    segmentCount: Int,
    segmentCapacity: Int = segmentCount,
    unrollSupportSearch: Boolean = false,
): String {
    require(segmentCount >= 3)
    require(segmentCapacity >= segmentCount)
    val supportSearchShader =
        if (unrollSupportSearch) {
            (0 until segmentCount).joinToString("") { index ->
                "{${supportStepShader(index.toString())}}"
            }
        } else {
            loopSupportSearchShader(segmentCapacity)
        }
    return convexBoundaryShaderSource(segmentCapacity, supportSearchShader)
}

@Language("AGSL")
private fun supportStepShader(@Language("AGSL") index: String): String =
    """
float4 line = supportLines[$index];
float signedDistance = dot(p - line.zw, line.xy);
if (signedDistance > tolerance) inside = false;
float distance = -signedDistance;
if (distance < selectedDistance - tolerance) {
  selectedDistance = distance;
  bestOutward = line.xy;
}
"""

@Language("AGSL")
private fun loopSupportSearchShader(segmentCapacity: Int): String =
    """
for (int i = 0; i < $segmentCapacity; ++i) {
  if (i >= activeSegmentCount) break;
  ${supportStepShader("i")}
}
"""

@Language("AGSL")
private fun convexBoundaryShaderSource(
    segmentCapacity: Int,
    @Language("AGSL") supportSearchShader: String,
): String =
    """
uniform float2 origin;
uniform float geometryScale;
uniform int activeSegmentCount;
uniform float4 segments[$segmentCapacity];
uniform float segmentNormalSigns[$segmentCapacity];
uniform float4 supportLines[$segmentCapacity];
float boundaryTolerance(float2 p) {
  float scale = max(geometryScale, max(abs(p.x), abs(p.y)));
  return 9.5367432e-7 * scale;
}
bool containsPoint(float2 p) {
  float tolerance = boundaryTolerance(p);
  for (int i = 0; i < $segmentCapacity; ++i) {
    if (i >= activeSegmentCount) break;
    float4 line = supportLines[i];
    if (dot(p - line.zw, line.xy) > tolerance) return false;
  }
  return true;
}
float3 nearestBoundaryWithPosition(
  float2 p,
  float maximumDistance,
  float normalBlendWidth,
  out float2 closest
) {
  float tolerance = boundaryTolerance(p);
  float selectedDistance = 3.402823466e+38;
  float2 bestOutward = float2(0.0, -1.0);
  bool inside = true;
  $supportSearchShader
  if (inside) {
    float distance = max(selectedDistance, 0.0);
    closest = p + bestOutward * distance;
    if (normalBlendWidth > 0.0) {
      float2 weighted = float2(0.0);
      float totalWeight = 0.0;
      for (int i = 0; i < $segmentCapacity; ++i) {
        if (i >= activeSegmentCount) break;
        float4 line = supportLines[i];
        float candidateDistance = max(-dot(p - line.zw, line.xy), 0.0);
        float weight = clamp(1.0 - (candidateDistance - distance) / normalBlendWidth, 0.0, 1.0);
        weight = weight * weight * (3.0 - 2.0 * weight);
        weighted += line.xy * weight;
        totalWeight += weight;
      }
      if (totalWeight > 0.0) bestOutward = weighted / totalWeight;
    }
    return float3(distance, bestOutward);
  }
  selectedDistance = 3.402823466e+38;
  float2 bestDelta = float2(0.0);
  float2 bestTangent = float2(1.0, 0.0);
  float bestNormalSign = 1.0;
  float secondDistance = 3.402823466e+38;
  bool hasBest = false;
  bool hasSecond = false;
  float searchDistance = maximumDistance + tolerance * float(activeSegmentCount);
  for (int i = 0; i < $segmentCapacity; ++i) {
    if (i >= activeSegmentCount) break;
    float4 segment = segments[i];
    float2 a = segment.xy;
    float2 b = segment.zw;
    float2 lower = max(min(a, b) - p, p - max(a, b));
    if (max(lower.x, lower.y) > min(selectedDistance, searchDistance) + tolerance * 2.0) continue;
    float2 ab = b - a;
    float denominator = dot(ab, ab);
    if (!(denominator > 0.0)) continue;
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
      bestNormalSign = segmentNormalSigns[i];
      hasBest = true;
    } else if (!hasSecond || distance < secondDistance) {
      secondDistance = distance;
      hasSecond = true;
    }
  }
  closest = p + bestDelta;
  float tangentLength = length(bestTangent);
  float2 outward =
    tangentLength > 0.0
      ? float2(bestTangent.y, -bestTangent.x) / tangentLength * bestNormalSign
      : float2(0.0, -1.0);
  if (normalBlendWidth > 0.0 && hasSecond &&
      secondDistance - selectedDistance < normalBlendWidth) {
    float2 weighted = float2(0.0);
    float totalWeight = 0.0;
    for (int i = 0; i < $segmentCapacity; ++i) {
      if (i >= activeSegmentCount) break;
      float4 segment = segments[i];
      float2 a = segment.xy;
      float2 b = segment.zw;
      float2 ab = b - a;
      float denominator = dot(ab, ab);
      if (!(denominator > 0.0)) continue;
      float t = clamp(dot(p - a, ab) / denominator, 0.0, 1.0);
      float distance = length(a + t * ab - p);
      float weight = clamp(1.0 - (distance - selectedDistance) / normalBlendWidth, 0.0, 1.0);
      weight = weight * weight * (3.0 - 2.0 * weight);
      float tangent = length(ab);
      if (weight > 0.0 && tangent > 0.0) {
        weighted += float2(ab.y, -ab.x) / tangent * segmentNormalSigns[i] * weight;
        totalWeight += weight;
      }
    }
    if (totalWeight > 0.0) outward = weighted / totalWeight;
  }
  return float3(selectedDistance, outward);
}
float3 nearestBoundaryWithPosition(float2 p, float maximumDistance, out float2 closest) {
  return nearestBoundaryWithPosition(p, maximumDistance, 0.0, closest);
}
float3 nearestBoundaryWithPosition(float2 p, out float2 closest) {
  return nearestBoundaryWithPosition(p, 3.402823466e+38, closest);
}
float3 nearestBoundary(float2 p) {
  float2 closest;
  return nearestBoundaryWithPosition(p, closest);
}
"""
