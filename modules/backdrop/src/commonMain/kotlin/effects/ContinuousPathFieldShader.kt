package top.ltfan.m3x.backdrop.effects

import org.intellij.lang.annotations.Language

/** Default G2 corners. Coordinates in each corner increase toward the inside of the rectangle. */
@Language("AGSL")
internal const val ContinuousPathFieldShader =
    """
    uniform float2 dimensions;
    uniform float foldAll;
    uniform float capsuleMode;
    uniform float4 slopes;
    uniform float4 horizontal0, horizontal1, horizontal2, horizontal3;
    uniform float4 vertical0, vertical1, vertical2, vertical3;
    uniform float4 corner0, corner1, corner2, corner3;

    float2 curvePoint(float4 c, float y, float t) {
      return float2(((c.w * t + c.z) * t + c.y) * t + c.x, y * t * t * t);
    }
    float2 tangent(float4 c, float y, float t) {
      return float2((3.0 * c.w * t + 2.0 * c.z) * t + c.y, 3.0 * y * t * t);
    }
    float3 higher(float3 a, float3 b) {
      return a.x > b.x ? a : b;
    }

    // Below 0.77 radii the tangent projection has a single zero. Bound the closest point by a
    // 1/64 parameter interval, use its chord for distance and interpolate the tangent for the normal.
    float3 nearCurve(float2 p, float4 c, float y) {
      float lo = 0.0, hi = 1.0;
      for (int i = 0; i < 6; ++i) {
        float t = (lo + hi) * .5;
        if (dot(p - curvePoint(c, y, t), tangent(c, y, t)) > 0.0) lo = t;
        else hi = t;
      }
      float2 q = curvePoint(c, y, lo), r = curvePoint(c, y, hi);
      float2 e = r - q, h = p - q;
      float d = length(h - e * clamp(dot(e, h) / dot(e, e), 0.0, 1.0));
      float a = dot(h, tangent(c, y, lo)), b = dot(r - p, tangent(c, y, hi));
      float2 v = tangent(c, y, mix(lo, hi, clamp(a / max(a + b, 1.e-15), 0.0, 1.0)));
      return float3(dot(float2(-e.y, e.x), h) > 0.0 ? d : -d, normalize(float2(-v.y, v.x)));
    }

    float3 supportAt(float2 p, float4 c, float y, float t) {
      float2 v = tangent(c, y, t);
      float2 n = normalize(float2(-v.y, v.x));
      return float3(dot(n, p - curvePoint(c, y, t)), n);
    }

    // Near the medial axis there can be several local maxima. Keep endpoint candidates separate
    // so a straight edge cannot displace the interior peak before its secant refinement.
    float3 deepCurve(float2 p, float4 c, float y) {
      float3 best = float3(-1.e20, 0.0, 0.0);
      float win = 0.0;
      for (int i = 1; i < 16; ++i) {
        float t = float(i) / 16.0;
        float3 candidate = supportAt(p, c, y, t);
        if (candidate.x > best.x) {
          best = candidate;
          win = t;
        }
      }
      best = higher(best, float3(-p.y, 0.0, -1.0));
      best = higher(best, supportAt(p, c, y, 1.0));
      float f = dot(p - curvePoint(c, y, win), tangent(c, y, win));
      float nextT = win + (f > 0.0 ? .0625 : -.0625);
      float g = dot(p - curvePoint(c, y, nextT), tangent(c, y, nextT));
      float t = mix(win, nextT, abs(f) / max(abs(f) + abs(g), 1.e-15));
      return higher(best, supportAt(p, c, y, t));
    }

    // A capsule end consists of one cubic and an arc reaching the short axis.
    // A rectangle corner has a second cubic on the opposite side of the arc.
    float3 cornerField(float2 pt, float4 horizontal, float4 vertical, float4 params, float slope) {
      bool capsule = capsuleMode > .5;
      bool flip = !capsule && pt.y > pt.x;
      float2 p = flip ? pt.yx : pt;
      float radius = params.x;
      float3 result = float3(-p.y, 0.0, -1.0);
      if (radius <= 0.0) {
        if (p.x < 0.0) result = float3(length(p), normalize(p));
      } else if (p.x < max(1.32, max(horizontal.x, vertical.x)) * radius) {
        p /= radius;
        float4 c = flip ? vertical : horizontal;
        float2 w = p - params.y;
        float len = length(w);
        float3 arc = float3(len - params.z, w / max(len, 1.e-15));
        bool inArc = w.x <= w.y * slope;
        if (p.y <= .77) {
          if (p.x < c.x) result = (inArc ? arc : nearCurve(p, c, params.w)) * float3(radius, 1.0, 1.0);
        } else {
          float3 s = deepCurve(p, c, params.w);
          if (!capsule) s = higher(s, deepCurve(p.yx, flip ? horizontal : vertical, params.w).xzy);
          if (inArc && w.x <= 0.0 && len > 0.0) s = higher(s, arc);
          result = s * float3(radius, 1.0, 1.0);
        }
      }
      return flip ? result.xzy : result;
    }

    float4 main(float2 p) {
      float2 b = dimensions - p;
      float2 q = min(p, b);
      // Each opposite corner is bounded by the nearest edge in this band.
      if (foldAll > .5 || min(q.x, q.y) <= .25 * min(dimensions.x, dimensions.y)) {
        bool l = p.x <= b.x, t = p.y <= b.y;
        float4 h = t ? (l ? horizontal0 : horizontal1) : (l ? horizontal3 : horizontal2);
        float4 v = t ? (l ? vertical0 : vertical1) : (l ? vertical3 : vertical2);
        float4 c = t ? (l ? corner0 : corner1) : (l ? corner3 : corner2);
        float slope = t ? (l ? slopes.x : slopes.y) : (l ? slopes.w : slopes.z);
        bool rotate = capsuleMode > .5 && dimensions.y > dimensions.x;
        float3 d = cornerField(rotate ? q.yx : q, h, v, c, slope);
        float2 n = rotate ? d.zy : d.yz;
        return float4(d.x, n * float2(l ? 1.0 : -1.0, t ? 1.0 : -1.0), 1.0);
      }
      float3 d = cornerField(p, horizontal0, vertical0, corner0, slopes.x);
      d = higher(d, cornerField(float2(b.x, p.y), horizontal1, vertical1, corner1, slopes.y) * float3(1, -1, 1));
      d = higher(d, cornerField(b, horizontal2, vertical2, corner2, slopes.z) * float3(1, -1, -1));
      d = higher(d, cornerField(float2(p.x, b.y), horizontal3, vertical3, corner3, slopes.w) * float3(1, 1, -1));
      return float4(d, 1.0);
    }
    """
        .trimIndent()
