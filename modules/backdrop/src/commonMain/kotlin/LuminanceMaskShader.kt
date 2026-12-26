package top.ltfan.m3x.backdrop

internal val LuminanceMaskShader =
    BuiltinRuntimeShader(
        """
        uniform shader content;
        half4 main(float2 p) {
          half4 c = content.eval(p);
          half a = clamp(dot(c.rgb, half3(0.2126, 0.7152, 0.0722)), 0.0, 1.0);
          return half4(a);
        }
        """
            .trimIndent(),
    )
