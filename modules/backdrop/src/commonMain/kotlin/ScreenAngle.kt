package top.ltfan.m3x.backdrop

import top.ltfan.math.Angle
import top.ltfan.math.AngleArc

/** Physical screen directions, measured in positive turns from the left toward the top. */
public object ScreenAngle {
    /** Points toward the left edge at zero degrees. */
    public val Left: Angle = Angle.Zero

    /** Points toward the top edge at 90 degrees. */
    public val Top: Angle = Angle.QuarterTurn

    /** Points toward the right edge at 180 degrees. */
    public val Right: Angle = Angle.HalfTurn

    /** Points toward the bottom edge at 270 degrees. */
    public val Bottom: Angle = Angle.QuarterTurn * 3

    /** Reflects a screen angle about the vertical axis. */
    public fun mirror(angle: Angle): Angle = (Right - angle).normalized()
}

internal val NormalAngleTolerance: Angle = Angle.fromDegrees(.001)

internal fun AngleArc.writeShaderValues(values: FloatArray, offset: Int) {
    values[offset] = start.normalized().radians.toFloat()
    values[offset + 1] =
        sweep.radians.coerceIn(-Float.MAX_VALUE.toDouble(), Float.MAX_VALUE.toDouble()).toFloat()
}

internal fun Set<AngleArc>.shaderValues(): FloatArray =
    FloatArray(size * 2).also { values ->
        forEachIndexed { index, arc -> arc.writeShaderValues(values, index * 2) }
    }

internal fun angleShader(): String =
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
