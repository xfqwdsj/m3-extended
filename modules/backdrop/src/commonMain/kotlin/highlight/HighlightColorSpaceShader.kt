package top.ltfan.m3x.backdrop.highlight

import androidx.compose.ui.graphics.Color
import org.intellij.lang.annotations.Language
import top.ltfan.m3x.backdrop.RuntimeShader

private val SrgbMidGray = Color(.5f, .5f, .5f)

internal fun RuntimeShader.bindHighlightColorSpace() {
    setColorUniform("srgbMidGray", SrgbMidGray)
}

internal fun RuntimeShader.bindHighlightLuminance(maximumGain: Float) {
    setFloatUniform("maximumLuminanceGain", maximumGain)
    bindHighlightColorSpace()
}

@Language("AGSL")
internal const val HighlightColorSpaceShader: String =
    """
    float3 decodeHighlightColor(float3 color, bool untagged) {
      if (!untagged) return toLinearSrgb(color);
      float3 v = abs(color);
      float3 linear = mix(v / 12.92, pow((v + 0.055) / 1.055, float3(2.4)), step(float3(0.04045), v));
      return sign(color) * linear;
    }
    float3 encodeExtendedSrgb(float3 color) {
      float3 v = abs(color);
      float3 encoded = mix(12.92 * v, 1.055 * pow(v, float3(1.0 / 2.4)) - 0.055,
          step(float3(0.0031308), v));
      return sign(color) * encoded;
    }
    half4 encodeBevel(float4 linearColor, bool untagged) {
      float alpha = linearColor.a;
      if (alpha <= 0.0) return half4(0.0);
      float3 color = linearColor.rgb / alpha;
      if (!untagged) return half4(fromLinearSrgb(color) * alpha, alpha);
      return half4(encodeExtendedSrgb(color) * alpha, alpha);
    }
    """
        .trimIndent()

// The face and vibrant matrices are calibrated in sRGB transfer space. A tagged midtone
// distinguishes linear targets while preserving the fast path on untagged layers.
@Language("AGSL")
internal const val GlassColorSpaceShader: String =
    HighlightColorSpaceShader +
        """
        layout(color) uniform float4 srgbMidGray;
        bool glassManaged() { return abs(srgbMidGray.r - .5) >= .005; }
        float3 glassToGamma(float3 rgb) {
          if (!glassManaged()) return rgb;
          return encodeExtendedSrgb(toLinearSrgb(rgb));
        }
        float3 glassFromGamma(float3 rgb) {
          if (!glassManaged()) return rgb;
          return fromLinearSrgb(decodeHighlightColor(rgb, true));
        }
        """
            .trimIndent()
