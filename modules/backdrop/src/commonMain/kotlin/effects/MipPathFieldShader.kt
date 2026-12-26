package top.ltfan.m3x.backdrop.effects

import org.intellij.lang.annotations.Language

/** Surface-local geometry, independent of the source atlas, lens and presentation transform. */
@Language("AGSL")
internal fun mipPathFieldShader(
    @Language("AGSL") boundaryShaderFunctions: String,
    paged: Boolean = false,
): String {
    val pointArgumentsShader = if (paged) "page, p" else "p"
    return """
$boundaryShaderFunctions
float4 main(float2 coord) {
  float2 p = coord - origin;
  ${if (paged) PageCoordinateShader else ""}
  float2 closest;
  float3 field = nearestBoundaryWithPosition($pointArgumentsShader, 65504.0, 1.0, closest);
  float distance = clamp(field.x, 0.000001, 65504.0);
  return float4(containsPoint($pointArgumentsShader) ? -distance : distance, field.yz, 1.0);
}
"""
}

@Language("AGSL")
internal const val PathFieldInputShader =
    """
    uniform float2 origin;
    uniform shader pathField;
    float signedBoundaryDistance(float2 p) { return pathField.eval(p).x; }
    """
        .trimIndent()

// Ray crossing parity composes by XOR, even when a chunk ends within a contour.
// Blend adjacent normals over the same one-pixel band as the segment search.
@Language("AGSL")
private const val CombineFieldsShader =
    """
    float3 combineFields(float3 a, float3 b) {
      bool inside = (a.x < 0.0) != (b.x < 0.0);
      float d = min(abs(a.x), abs(b.x));
      float w = 1.0 - smoothstep(0.0, 1.0, abs(abs(a.x) - abs(b.x)));
      float2 normal = abs(a.x) <= abs(b.x) ? a.yz + w * b.yz : b.yz + w * a.yz;
      return float3(inside ? -d : d, normal / (1.0 + w));
    }
    """
        .trimIndent()

@Language("AGSL")
internal const val MergePathFieldsShader =
    "" +
        """
        uniform shader leftField;
        uniform shader rightField;
        """
            .trimIndent() +
        CombineFieldsShader +
        """
        float4 main(float2 p) {
          return float4(combineFields(leftField.eval(p).xyz, rightField.eval(p).xyz), 1.0);
        }
        """
            .trimIndent()

// Page selection uses the horizontal coordinate so the vertical ring offset stays exact.
// A 65536px stride covers the 16384px surface limit plus exterior stroke room.
private const val PageStride = 65536
@Language("AGSL")
private const val PageCoordinateShader =
    """
    float page = floor((p.x + 32768.0) / $PageStride.0);
    p.x -= page * $PageStride.0;
    """
        .trimIndent()

@Language("AGSL")
internal const val PageSearchShader =
    "" +
        """
        uniform shader query;
        uniform int count;
        uniform float4 boxes[$MaxFieldPages];
        """
            .trimIndent() +
        CombineFieldsShader +
        """
        float4 main(float2 p) {
          float3 best = query.eval(p).xyz;
          for (int i = 1; i < $MaxFieldPages; ++i) {
            if (i >= count) break;
            float4 box = boxes[i];
            float2 delta = max(box.xy - p, p - box.zw);
            bool crosses = p.x < box.z && p.y >= box.y && p.y <= box.w;
            if (!crosses && max(delta.x, delta.y) > abs(best.x) + 1.5) continue;
            float3 candidate = query.eval(p + float2(float(i) * $PageStride.0, 0.0)).xyz;
            best = combineFields(best, candidate);
          }
          return float4(best, 1.0);
        }
        """
            .trimIndent()

// Separate child slots let the backend specialize the ring query independently of the lens.
@Language("AGSL")
internal const val DualPathFieldInputShader =
    """
    uniform float2 origin;
    uniform shader pathField;
    uniform shader ringField;
    float signedBoundaryDistance(float2 p) { return ringField.eval(p).x; }
    """
        .trimIndent()

@Language("AGSL")
internal const val CachedPathFieldShader =
    """
    uniform shader sdfField;
    uniform float4 sdfMap;
    float4 main(float2 p) {
      float3 data = sdfField.eval(p * sdfMap.z + sdfMap.xy).xyz;
      return float4(data.x * sdfMap.w, data.yz * 2.0, 1.0);
    }
    """
        .trimIndent()

@Language("AGSL")
internal const val OpticalBakeShader =
    """
    uniform shader pathField;
    uniform float2 origin;
    uniform float sdfStep;
    uniform float sdfRange;
    half4 main(float2 coord) {
      float3 field = pathField.eval(coord * sdfStep - origin).xyz;
      return half4(field.x / sdfRange, field.yz * .5, 1.0);
    }
    """
        .trimIndent()
