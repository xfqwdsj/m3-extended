package top.ltfan.m3x.backdrop.highlight

import org.intellij.lang.annotations.Language

@Language("AGSL")
internal fun roughSourceShader(capacity: Int): String =
    """
uniform shader source;
uniform float2 axis;
uniform float radius;
uniform float2 sourceSize;
layout(color) uniform float4 srgbMidGray;
$HighlightColorSpaceShader
float4 readLinear(float2 p, bool untagged) {
  if (p.x < 0.0 || p.y < 0.0 || p.x >= sourceSize.x || p.y >= sourceSize.y) return float4(0.0);
  float4 value = float4(source.eval(p));
  float3 rgb = value.a > 0.0 ? value.rgb / value.a : float3(0.0);
  return float4(decodeHighlightColor(rgb, untagged) * value.a, value.a);
}
half4 main(float2 p) {
  bool untagged = toLinearSrgb(srgbMidGray.rgb).r > 0.4;
  float4 sum = float4(0.0);
  float total = 0.0;
  for (int i = -$capacity; i <= $capacity; ++i) {
    float weight = max(0.0, radius + 1.0 - abs(float(i)));
    if (weight <= 0.0) continue;
    sum += readLinear(p + axis * float(i), untagged) * weight;
    total += weight;
  }
  sum /= total;
  return encodeBevel(sum, untagged);
}
"""
