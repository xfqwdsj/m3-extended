package top.ltfan.m3x.backdrop

import org.intellij.lang.annotations.Language

@Language("AGSL")
internal fun angleProfileShader(capacity: Int, suffix: String = ""): String =
    """
uniform int activeAngleProfileCount$suffix;
uniform float2 angleProfileRanges$suffix[$capacity];
uniform float2 angleProfileValues$suffix[$capacity];
uniform float4 angleProfileCurves$suffix[$capacity];
float angleProfileValue$suffix(float angle) {
  float result = 0.0;
  for (int i = 0; i < $capacity; ++i) {
    if (i >= activeAngleProfileCount$suffix) break;
    float progress = angleArcProgress(angle, angleProfileRanges$suffix[i]);
    if (progress < 0.0) continue;
    float2 values = angleProfileValues$suffix[i];
    result = mix(values.x, values.y, backdropCurve(progress, angleProfileCurves$suffix[i]));
  }
  return result;
}
"""
