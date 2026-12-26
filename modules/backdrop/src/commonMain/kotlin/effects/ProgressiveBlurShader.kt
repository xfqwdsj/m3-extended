package top.ltfan.m3x.backdrop.effects

import org.intellij.lang.annotations.Language
import top.ltfan.m3x.backdrop.BuiltinRuntimeShader
import top.ltfan.m3x.backdrop.backdropCurveShader

// The default x axis has a derivative of at least 0.75 throughout the interval.
@Language("AGSL")
private const val DefaultXParameterShader =
    """
    float t = x;
    for (int i = 0; i < 4; ++i) {
      float u = 1.0 - t;
      float derivative = 3.0 * (u * u * controls.x +
          2.0 * u * t * (controls.z - controls.x) + t * t * (1.0 - controls.z));
      t = clamp(t - (backdropCurveAxis(t, controls.x, controls.z) - x) / derivative, 0.0, 1.0);
    }
    return t;
    """
        .trimIndent()

internal enum class ProgressiveBlurCurveSolver(
    @param:Language("AGSL") private val parameterSolverShader: String? = null,
) {
    General,
    LinearX("return x;"),
    DefaultX(DefaultXParameterShader);

    val verticalKey = "ProgressiveBlurVertical/$name"
    val horizontalKey = "ProgressiveBlurHorizontal/$name"

    val verticalShader: BuiltinRuntimeShader by lazy {
        BuiltinRuntimeShader(progressiveBlurShader(vertical = true, solver = this))
    }
    val horizontalShader: BuiltinRuntimeShader by lazy {
        BuiltinRuntimeShader(progressiveBlurShader(vertical = false, solver = this))
    }

    @Language("AGSL")
    fun curveShaderSource(): String =
        parameterSolverShader?.let(::backdropCurveShader) ?: backdropCurveShader()
}

/**
 * A separable Gaussian whose radius follows the shared ramp curve at each pixel. Intensity is
 * derived from the coordinate so both passes share the ramp without an extra shader input.
 * Successive Gaussian quotients replace per-tap exponentials while retaining paired sample
 * positions and kernel support. Each blurred pixel initializes the recurrence with two
 * exponentials. See
 * [Incremental Computation of the Gaussian](https://developer.nvidia.com/gpugems/gpugems3/part-vi-gpu-computing/chapter-40-incremental-computation-gaussian).
 */
@Language("AGSL")
internal fun progressiveBlurShader(
    vertical: Boolean,
    solver: ProgressiveBlurCurveSolver = ProgressiveBlurCurveSolver.General,
): String =
    """
uniform shader content;
// The ramp's anchors in effect-layer pixels, including the surface origin inside that layer.
uniform vec2 anchors;
uniform vec2 positionTransform;
uniform float blurRadius;
uniform float radiusLimit;
uniform float axis;
uniform float4 curve;
uniform float2 intensities;
const float maxRadius = 150.0;
${solver.curveShaderSource()}
vec4 blur(vec2 coord, float radius) {
  if (radius <= 0.0) {
    return content.eval(coord);
  }
  // The local radius determines Gaussian spread, while tap selection rounds upward
  // to cover fractional radii.
  float r = ceil(radius);
  float sigma = max(radius / 2.0, 1e-4);
  float inv2Sigma2 = 1.0 / (2.0 * sigma * sigma);
  vec4 result = vec4(0.0);
  float weightSum = 0.0;
  // Successive Gaussian ratios differ by a constant factor: only two exponentials per pixel.
  float ratio = min(exp(-inv2Sigma2), 1.0);
  float ratioStep = min(exp(-2.0 * inv2Sigma2), 1.0);
  float wPrev = 1.0;
  result += wPrev * content.eval(coord);
  weightSum += wPrev;
  for (float i = 1.0; i < maxRadius; i += 2.0) {
    if (i >= r) { break; }
    float w1 = wPrev * ratio;
    ratio *= ratioStep;
    float w2 = w1 * ratio;
    ratio *= ratioStep;
    // A paired tap has i < radius and radius > 1, so its farther weight is at least exp(-8).
    float weight = w1 + w2;
    vec2 offset = ${if (vertical) "vec2(0.0, i + w2 / weight)" else "vec2(i + w2 / weight, 0.0)"};
    result += weight * content.eval(coord - offset);
    result += weight * content.eval(coord + offset);
    weightSum += 2.0 * weight;
    wPrev = w2;
  }
  if (r < maxRadius && mod(r, 2.0) == 1.0) {
    float w = wPrev * ratio;
    vec2 offset = ${if (vertical) "vec2(0.0, r)" else "vec2(r, 0.0)"};
    result += w * content.eval(coord - offset);
    result += w * content.eval(coord + offset);
    weightSum += 2.0 * w;
  }
  return result / max(weightSum, 1e-5);
}
vec4 main(vec2 coord) {
  float position = mix(coord.x, coord.y, axis) * positionTransform.x + positionTransform.y;
  // The ramp runs from its start anchor to its end anchor, which is what a brush of it paints.
  float ramp = (position - anchors.x) / (anchors.y - anchors.x);
  float intensity = mix(intensities.x, intensities.y, backdropCurve(clamp(ramp, 0.0, 1.0), curve));
  if (!(intensity > 0.0) || blurRadius <= 0.0) {
    return content.eval(coord);
  }
  return blur(coord, min(blurRadius * intensity, radiusLimit));
}
"""
