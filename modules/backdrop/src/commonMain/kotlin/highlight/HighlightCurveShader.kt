package top.ltfan.m3x.backdrop.highlight

import org.intellij.lang.annotations.Language
import top.ltfan.m3x.backdrop.StationaryXBezierParameterShader

/** Emits a two-step Newton solve for the default profile's x-axis parameterization. */
@Language("AGSL")
internal fun defaultProfileParameterShader(value: String): String =
    """
// The default x derivative is a quadratic Bernstein blend bounded below by 0.75.
float t = clamp($value, 0.0, 1.0);
for (int i = 0; i < 2; ++i) {
  float u = 1.0 - t;
  float derivative = 3.0 * (u * u * $DefaultProfileX1 +
      2.0 * u * t * ($DefaultProfileX2 - $DefaultProfileX1) + t * t * (1.0 - $DefaultProfileX2));
  t = clamp(t - (backdropCurveAxis(t, $DefaultProfileX1, $DefaultProfileX2) - $value) / derivative, 0.0, 1.0);
}
"""

@Language("AGSL")
internal const val HighlightCurveShader: String =
    "" +
        """
        float backdropCurveAxis(float t, float first, float second) {
          float inverse = 1.0 - t;
          return 3.0 * inverse * inverse * t * first + 3.0 * inverse * t * t * second + t * t * t;
        }
        float backdropCurveParameter(float x, float4 controls) {
          if (x <= 0.0 || x >= 1.0) return x;
        """
            .trimIndent() +
        StationaryXBezierParameterShader +
        """
          if (abs(controls.x - 0.333333333) < 0.0000001 &&
              abs(controls.z - 0.666666667) < 0.0000001) return x;
          if (controls.x == 0.1 && controls.z == 0.75) {
            // These controls keep the x derivative strictly positive across the curve.
            float t = x;
            for (int i = 0; i < 4; ++i) {
              float inverse = 1.0 - t;
              float derivative = 3.0 * (inverse * inverse * controls.x +
                  2.0 * inverse * t * (controls.z - controls.x) + t * t * (1.0 - controls.z));
              t = clamp(t - (backdropCurveAxis(t, controls.x, controls.z) - x) / derivative, 0.0, 1.0);
            }
            return t;
          }
          float low = 0.0;
          float high = 1.0;
          float t = x;
          for (int i = 0; i < 16; ++i) {
            t = (low + high) * 0.5;
            if (backdropCurveAxis(t, controls.x, controls.z) < x) low = t;
            else high = t;
          }
          return t;
        }
        bool isLinearCurve(float4 controls) {
          return controls.x == controls.y && controls.z == controls.w;
        }
        float backdropCurve(float x, float4 controls) {
          if (isLinearCurve(controls)) return x;
          return clamp(backdropCurveAxis(backdropCurveParameter(x, controls), controls.y, controls.w), 0.0, 1.0);
        }
        """
            .trimIndent()
