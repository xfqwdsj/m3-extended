package top.ltfan.m3x.backdrop.internal

import top.ltfan.m3x.backdrop.BuiltinRuntimeShader

internal val SourceBoundaryShader =
    BuiltinRuntimeShader(
        """
        uniform shader content;
        uniform float4 sourceBounds;
        uniform float2 origin;
        uniform int tileMode;
        float2 mapTexel(float2 p) {
          float2 first = sourceBounds.xy + 0.5;
          float2 last = sourceBounds.zw - 0.5;
          if (tileMode == 0) return clamp(p, first, last);
          float2 extent = sourceBounds.zw - sourceBounds.xy;
          float2 index = p - first;
          if (tileMode == 1) return first + mod(mod(index, extent) + extent, extent);
          float2 period = 2.0 * extent;
          float2 phase = mod(mod(index, period) + period, period);
          return first + min(phase, period - 1.0 - phase);
        }
        float4 texel(float2 p) {
          return content.eval(mapTexel(p) - origin);
        }
        float4 main(float2 coord) {
          float2 p = coord + origin;
          if (tileMode == 0) {
            return content.eval(clamp(p, sourceBounds.xy + 0.5, sourceBounds.zw - 0.5) - origin);
          }
          float2 base = floor(p - 0.5) + 0.5;
          float2 fraction = p - base;
          return mix(mix(texel(base), texel(base + float2(1.0, 0.0)), fraction.x),
                 mix(texel(base + float2(0.0, 1.0)), texel(base + float2(1.0, 1.0)), fraction.x),
                 fraction.y);
        }
        """
            .trimIndent(),
    )
