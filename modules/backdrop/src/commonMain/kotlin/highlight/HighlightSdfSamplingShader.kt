package top.ltfan.m3x.backdrop.highlight

import org.intellij.lang.annotations.Language

@Language("AGSL")
internal fun sdfGeometryShader(usesValidityMask: Boolean) =
    "" +
        """
        uniform float4 sdfMap;
        uniform shader sdfField;
        float4 sampleSdfNearest(float2 p) {
        """
            .trimIndent() +
        if (usesValidityMask) {
            """
            half4 field = sdfField.eval(p * sdfMap.z + sdfMap.xy);
            float validity = float(field.a);
            if (validity < 0.99) return float4(sdfMap.w, 0.0, 0.0, 0.0);
            float3 data = (float3(field.rgb) * (255.0 / validity) - 128.0) / 127.0;
            """
                .trimIndent()
        } else {
            """
            float3 data =
              (float3(sdfField.eval(p * sdfMap.z + sdfMap.xy).rgb) * 255.0 - 128.0) / 127.0;
            float validity = 1.0;
            """
                .trimIndent()
        } +
        """
          float distance = min(abs(data.x * sdfMap.w), sdfMap.w);
          float magnitude = length(data.yz);
          float2 normal = magnitude > 0.01 ? data.yz / magnitude : float2(0.0, -1.0);
          return float4(distance, normal, validity);
        }
        """
            .trimIndent()
