package top.ltfan.m3x.backdrop.internal

import org.intellij.lang.annotations.Language

@Language("AGSL")
internal const val AnalyticBoundaryShaderFunctions: String =
    """
    uniform float2 origin;
    uniform float geometryScale;
    uniform float4 boundaryBounds;
    uniform float4 cornerRadii;
    float boundaryTolerance(float2 p) {
      float scale = max(geometryScale, max(abs(p.x), abs(p.y)));
      return 9.5367432e-7 * scale;
    }
    float4 chooseBoundary(float4 best, float2 p, float2 position, float2 outward, float tolerance, inout float2 bestPosition) {
      float distance = length(p - position);
      if (best.w < 0.5 || distance < best.x - tolerance) {
        bestPosition = position;
        return float4(distance, outward, 1.0);
      }
      return best;
    }
    float2 nearestBoundaryCandidate(float2 p, out float distance, out float2 outward, out float2 closest) {
      float left = boundaryBounds.x;
      float top = boundaryBounds.y;
      float right = boundaryBounds.z;
      float bottom = boundaryBounds.w;
      float4 radii = cornerRadii;
      float tolerance = boundaryTolerance(p);
      float4 best = float4(3.402823466e+38, 0.0, -1.0, 0.0);
      float2 bestPosition = float2(0.0);
      float x = clamp(p.x, left + radii.x, right - radii.y);
      best = chooseBoundary(best, p, float2(x, top), float2(0.0, -1.0), tolerance, bestPosition);
      float y = clamp(p.y, top + radii.y, bottom - radii.z);
      best = chooseBoundary(best, p, float2(right, y), float2(1.0, 0.0), tolerance, bestPosition);
      x = clamp(p.x, left + radii.w, right - radii.z);
      best = chooseBoundary(best, p, float2(x, bottom), float2(0.0, 1.0), tolerance, bestPosition);
      y = clamp(p.y, top + radii.x, bottom - radii.w);
      best = chooseBoundary(best, p, float2(left, y), float2(-1.0, 0.0), tolerance, bestPosition);
      float2 delta = p - float2(left + radii.x, top + radii.x);
      if (radii.x > 0.0 && delta.x <= 0.0 && delta.y <= 0.0) {
        float length = length(delta);
        float2 normal = length > 0.0 ? delta / length : float2(0.0, -1.0);
        best = chooseBoundary(best, p, float2(left + radii.x, top + radii.x) + normal * radii.x, normal, tolerance, bestPosition);
      }
      delta = p - float2(right - radii.y, top + radii.y);
      if (radii.y > 0.0 && delta.x >= 0.0 && delta.y <= 0.0) {
        float length = length(delta);
        float2 normal = length > 0.0 ? delta / length : float2(0.0, -1.0);
        best = chooseBoundary(best, p, float2(right - radii.y, top + radii.y) + normal * radii.y, normal, tolerance, bestPosition);
      }
      delta = p - float2(right - radii.z, bottom - radii.z);
      if (radii.z > 0.0 && delta.x >= 0.0 && delta.y >= 0.0) {
        float length = length(delta);
        float2 normal = length > 0.0 ? delta / length : float2(0.0, 1.0);
        best = chooseBoundary(best, p, float2(right - radii.z, bottom - radii.z) + normal * radii.z, normal, tolerance, bestPosition);
      }
      delta = p - float2(left + radii.w, bottom - radii.w);
      if (radii.w > 0.0 && delta.x <= 0.0 && delta.y >= 0.0) {
        float length = length(delta);
        float2 normal = length > 0.0 ? delta / length : float2(0.0, 1.0);
        best = chooseBoundary(best, p, float2(left + radii.w, bottom - radii.w) + normal * radii.w, normal, tolerance, bestPosition);
      }
      distance = best.x;
      outward = best.yz;
      closest = bestPosition;
      return bestPosition;
    }
    bool containsPoint(float2 p) {
      if (p.x < boundaryBounds.x || p.x > boundaryBounds.z || p.y < boundaryBounds.y || p.y > boundaryBounds.w) return false;
      float4 r = cornerRadii;
      if (r.x > 0.0 && p.x < boundaryBounds.x + r.x && p.y < boundaryBounds.y + r.x && dot(p - float2(boundaryBounds.x + r.x, boundaryBounds.y + r.x), p - float2(boundaryBounds.x + r.x, boundaryBounds.y + r.x)) > r.x * r.x) return false;
      if (r.y > 0.0 && p.x > boundaryBounds.z - r.y && p.y < boundaryBounds.y + r.y && dot(p - float2(boundaryBounds.z - r.y, boundaryBounds.y + r.y), p - float2(boundaryBounds.z - r.y, boundaryBounds.y + r.y)) > r.y * r.y) return false;
      if (r.z > 0.0 && p.x > boundaryBounds.z - r.z && p.y > boundaryBounds.w - r.z && dot(p - float2(boundaryBounds.z - r.z, boundaryBounds.w - r.z), p - float2(boundaryBounds.z - r.z, boundaryBounds.w - r.z)) > r.z * r.z) return false;
      if (r.w > 0.0 && p.x < boundaryBounds.x + r.w && p.y > boundaryBounds.w - r.w && dot(p - float2(boundaryBounds.x + r.w, boundaryBounds.w - r.w), p - float2(boundaryBounds.x + r.w, boundaryBounds.w - r.w)) > r.w * r.w) return false;
      return true;
    }
    float3 nearestBoundaryWithPosition(float2 p, out float2 closest) {
      float distance;
      float2 outward;
      nearestBoundaryCandidate(p, distance, outward, closest);
      return float3(distance, outward);
    }
    float3 nearestBoundary(float2 p) { float distance; float2 outward; float2 closest; nearestBoundaryCandidate(p, distance, outward, closest); return float3(distance, outward); }
    """
        .trimIndent()
