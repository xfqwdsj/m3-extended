package top.ltfan.m3x.backdrop

import org.intellij.lang.annotations.Language

@Language("AGSL")
internal const val AngleShader: String =
    """
    float angleFromNormal(float2 normal) {
      float2 source = -normal;
      float angle;
      if (source.x == 0.0) {
        angle = source.y < 0.0 ? -1.5707963267948966 : 1.5707963267948966;
      } else {
        angle = atan(source.y / source.x);
        if (source.x < 0.0) angle += source.y < 0.0 ? -3.141592653589793 : 3.141592653589793;
      }
      float2 estimate = float2(cos(angle), sin(angle));
      angle += (estimate.x * source.y - estimate.y * source.x) /
          max(dot(estimate, source), 0.000001);
      if (angle < 0.0) angle += 6.28318530718;
      return angle >= 6.28318530718 ? 0.0 : angle;
    }
    float angleArcProgress(float angle, float2 range) {
      const float turn = 6.28318530718;
      const float tolerance = 0.00001745329252;
      float span = abs(range.y);
      float distance = range.y < 0.0 ? range.x - angle : angle - range.x;
      if (distance < 0.0) distance += turn;
      if (distance >= turn) distance = 0.0;
      if (span > 0.0 && distance <= span) return distance / span;
      float fromStart = distance == 0.0 ? 0.0 : turn - distance;
      float fromEnd = distance - span;
      if (span == 0.0) return min(distance, fromStart) <= tolerance ? 0.0 : -1.0;
      if (fromStart <= tolerance && fromStart <= fromEnd) return 0.0;
      return fromEnd <= tolerance ? 1.0 : -1.0;
    }
    bool angleInRange(float angle, float2 range) {
      return angleArcProgress(angle, range) >= 0.0;
    }
    """
        .trimIndent()
