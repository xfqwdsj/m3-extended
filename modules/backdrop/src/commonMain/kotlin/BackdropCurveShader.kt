package top.ltfan.m3x.backdrop

import org.intellij.lang.annotations.Language
import top.ltfan.math.CubicBezier
import top.ltfan.math.CubicBezierResponse
import top.ltfan.math.UnitCurve

internal const val DefaultBackdropCurveX1 = 0.35f
internal const val DefaultBackdropCurveX2 = 0.6f
internal const val BackdropBezierBisectionSteps = 16

internal val DefaultBackdropCurve: UnitCurve =
    CubicBezier.unit(DefaultBackdropCurveX1, 0f, DefaultBackdropCurveX2, 1f).asUnitCurve()

internal val UnitCurve.supportsShaderEvaluation: Boolean
    get() = this === UnitCurve.Linear || this is CubicBezierResponse

internal fun UnitCurve.requireShaderEvaluation() {
    require(supportsShaderEvaluation) {
        "Backdrop shaders require UnitCurve.Linear or a response from CubicBezier.asUnitCurve()"
    }
}

internal fun UnitCurve.shaderControls(): FloatArray = FloatArray(4).also { writeShaderControls(it) }

internal fun UnitCurve.writeShaderControls(values: FloatArray, offset: Int = 0) {
    when {
        this === UnitCurve.Linear -> {
            values[offset] = 0f
            values[offset + 1] = 0f
            values[offset + 2] = 1f
            values[offset + 3] = 1f
        }
        this is CubicBezierResponse -> {
            values[offset] = bezier.control1.x.toFloat()
            values[offset + 1] = bezier.control1.y.toFloat()
            values[offset + 2] = bezier.control2.x.toFloat()
            values[offset + 3] = bezier.control2.y.toFloat()
        }
        else -> requireShaderEvaluation()
    }
}

@Language("AGSL")
internal const val StationaryXBezierParameterShader: String =
    """
    if (controls.x == 1.0 && controls.z == 0.0) {
      float lowerX = min(x, 1.0 - x);
      float displacement = -pow((0.5 - lowerX) * 0.25, 0.333333333333);
      float t = lowerX / (4.0 * (displacement * (displacement - 0.5) + 0.25));
      return x <= 0.5 ? t : 1.0 - t;
    }
    """
        .trimIndent()

@Language("AGSL")
private const val GeneralBezierInverseShader: String =
    StationaryXBezierParameterShader +
        """
        float low = 0.0;
        float high = 1.0;
        float t = x;
        for (int i = 0; i < $BackdropBezierBisectionSteps; i++) {
          t = (low + high) * 0.5;
          if (backdropCurveAxis(t, controls.x, controls.z) < x) low = t;
          else high = t;
        }
        return t;
        """
            .trimIndent()

/** Shared evaluation with a parameter solver selected for the controls supplied by the caller. */
@Language("AGSL")
internal fun backdropCurveShader(
    @Language("AGSL") parameterSolverShader: String = GeneralBezierInverseShader,
): String =
    "" +
        """
        float backdropCurveAxis(float t, float first, float second) {
          float inverse = 1.0 - t;
          return 3.0 * inverse * inverse * t * first + 3.0 * inverse * t * t * second + t * t * t;
        }
        float backdropCurveParameter(float x, float4 controls) {
        """
            .trimIndent() +
        parameterSolverShader +
        """
        }
        float backdropCurve(float x, float4 controls) {
          if (x <= 0.0) return 0.0;
          if (x >= 1.0) return 1.0;
          if (controls.x == controls.y && controls.z == controls.w) return x;
          return clamp(backdropCurveAxis(backdropCurveParameter(x, controls), controls.y, controls.w), 0.0, 1.0);
        }
        """
            .trimIndent()
