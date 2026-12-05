package top.ltfan.m3x.backdrop.effects

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.abs
import kotlin.math.ceil
import top.ltfan.m3x.backdrop.BackdropAxis
import top.ltfan.m3x.backdrop.BackdropBezierBisectionSteps
import top.ltfan.m3x.backdrop.BackdropEdge
import top.ltfan.m3x.backdrop.BackdropEffectScope
import top.ltfan.m3x.backdrop.BackdropInsets
import top.ltfan.m3x.backdrop.BackdropRamp
import top.ltfan.m3x.backdrop.BackdropSampling
import top.ltfan.m3x.backdrop.BackdropSide
import top.ltfan.m3x.backdrop.BuiltinRuntimeShader
import top.ltfan.m3x.backdrop.DefaultBackdropCurveX1
import top.ltfan.m3x.backdrop.DefaultBackdropCurveX2
import top.ltfan.m3x.backdrop.backdropCurveShader
import top.ltfan.m3x.backdrop.backdropRampEnds
import top.ltfan.m3x.backdrop.coveredInsets
import top.ltfan.m3x.backdrop.isRuntimeShaderSupported
import top.ltfan.m3x.backdrop.requireShaderEvaluation
import top.ltfan.m3x.backdrop.shaderControls
import top.ltfan.m3x.backdrop.side
import top.ltfan.math.CubicBezier
import top.ltfan.math.CubicBezierResponse
import top.ltfan.math.UnitCurve
import top.ltfan.math.UnitCurveWithExtrema

/**
 * Strength of a progressive ramp at [position], which is measured from the edge the ramp runs from:
 * one at that edge and zero at the opposite one. This is the same profile [progressiveBlur] sends
 * to its shader, so a mask that draws it stays aligned with the blur it covers.
 */
public fun progressiveBackdropStrength(
    position: Float,
    ramp: BackdropRamp = BackdropRamp(),
): Float = ramp.intensityAt(1f - position)

/**
 * Applies spatially varying blur controlled by [ramp] along [edge]. Anchors determine the
 * transition span and any coverage beyond the surface; changing drawing insets clips it without
 * moving it.
 *
 * Radius and ramp endpoint multipliers must be finite and non-negative. Their products must stay
 * finite, and anchors must resolve to a finite increasing span so sampling stays well-defined. The
 * shader evaluates the shared curve per pixel. Use [UnitCurve.Linear] or a Bézier response from
 * [CubicBezier.asUnitCurve]. When runtime shaders are unavailable, this operation preserves its
 * input and requests no coverage. Zero radius behaves the same way. Radius and endpoint intensities
 * are validated before either early return; anchors are resolved only when the shader algorithm
 * runs.
 */
public fun BackdropEffectScope.progressiveBlur(
    radius: Float,
    edge: BackdropEdge,
    ramp: BackdropRamp = BackdropRamp(),
) {
    progressiveBlurImpl(radius, edge, ramp, isRuntimeShaderSupported())
}

internal fun BackdropEffectScope.progressiveBlurImpl(
    radius: Float,
    edge: BackdropEdge,
    ramp: BackdropRamp,
    supported: Boolean,
) {
    validateProgressiveBlur(radius, ramp)
    val curve = ramp.curve
    curve.requireShaderEvaluation()
    val curveSolver = curve.progressiveBlurCurveSolver()
    val startIntensity = ramp.from
    val endIntensity = ramp.to
    if (radius == 0f || !supported) return

    val geometry = progressiveBlurGeometry(size, layoutDirection, edge, ramp) ?: return
    val controls = curve.shaderControls()
    val vertical = geometry.side.isVertical
    val axis = if (vertical) 1f else 0f
    cover(geometry.coverage)
    val anchorStart = if (vertical) geometry.start.y else geometry.start.x
    val anchorEnd = if (vertical) geometry.end.y else geometry.end.x
    val radiusLimit = progressiveBlurRadiusLimit(radius, ramp)
    runtimeShaderEffect(
        key = curveSolver.verticalKey,
        program = curveSolver.verticalShader,
        uniformShaderName = "content",
        sampling = progressiveBlurSampling(true, vertical, radius, ramp, anchorStart, anchorEnd),
    ) {
        val room = extension
        val offset = if (vertical) room.top else room.left
        setFloatUniform("anchors", anchorStart, anchorEnd)
        setFloatUniform("positionTransform", 1f, -offset)
        setFloatUniform("blurRadius", radius)
        setFloatUniform("radiusLimit", radiusLimit)
        setFloatUniform("axis", axis)
        setFloatUniform("curve", controls)
        setFloatUniform("intensities", startIntensity, endIntensity)
    }
    runtimeShaderEffect(
        key = curveSolver.horizontalKey,
        program = curveSolver.horizontalShader,
        uniformShaderName = "content",
        sampling = progressiveBlurSampling(false, vertical, radius, ramp, anchorStart, anchorEnd),
    ) {
        val room = extension
        val offset = if (vertical) room.top else room.left
        setFloatUniform("anchors", anchorStart, anchorEnd)
        setFloatUniform("positionTransform", 1f, -offset)
        setFloatUniform("blurRadius", radius)
        setFloatUniform("radiusLimit", radiusLimit)
        setFloatUniform("axis", axis)
        setFloatUniform("curve", controls)
        setFloatUniform("intensities", startIntensity, endIntensity)
    }
}

internal fun progressiveBlurRadiusLimit(radius: Float, ramp: BackdropRamp): Float =
    radius * maxOf(ramp.from, ramp.to)

// Binary32 unit roundoff for normalized and polynomial shader arithmetic.
private const val ShaderUnitRoundoff = 1.0 / 16_777_216

internal fun progressiveBlurSampling(
    vertical: Boolean,
    verticalRamp: Boolean,
    radius: Float,
    ramp: BackdropRamp,
    anchorStart: Float,
    anchorEnd: Float,
    gridScale: Float = 1f,
): BackdropSampling {
    val gridRadius = radius * gridScale
    val radiusLimit = progressiveBlurRadiusLimit(gridRadius, ramp)
    val minimum = minOf(ramp.from, ramp.to).toDouble()
    val maximum = maxOf(ramp.from, ramp.to).toDouble()
    val span = anchorEnd - anchorStart
    if (radiusLimit == 0f) return BackdropSampling.Identity
    if (minimum == maximum || !span.isFinite() || span == 0f) {
        val support = progressiveBlurKernelSupport(radiusLimit) / gridScale
        return if (vertical) BackdropSampling.outsets(0f, support, 0f, support)
        else BackdropSampling.outsets(support, 0f, support, 0f)
    }

    val originalCurve = ramp.curve
    val curve =
        if (
            originalCurve is CubicBezierResponse &&
                originalCurve.bezier.control1.x.toFloat() ==
                    originalCurve.bezier.control1.y.toFloat() &&
                originalCurve.bezier.control2.x.toFloat() ==
                    originalCurve.bezier.control2.y.toFloat()
        )
            UnitCurve.Linear
        else originalCurve
    // Shader-backed curves supply analytic extrema. A general evaluator can only promise
    // the full unit range without a separate extrema capability.
    val extrema = curve as? UnitCurveWithExtrema
    val asBezier = curve as? CubicBezierResponse
    val weightError =
        if (asBezier == null) 0.0
        else {
            val solver = curve.progressiveBlurCurveSolver()
            val parameterError =
                if (solver == ProgressiveBlurCurveSolver.General) {
                    1.0 / (1 shl BackdropBezierBisectionSteps)
                } else 0.0
            val velocity =
                3.0 *
                    maxOf(
                        abs(asBezier.bezier.control1.y),
                        abs(asBezier.bezier.control2.y - asBezier.bezier.control1.y),
                        abs(1.0 - asBezier.bezier.control2.y),
                    )
            // The general inverse can stop at either side of a bracket. The remaining terms
            // account for float conversion, curve evaluation, and the specialized inverse.
            velocity * (parameterError + 32 * ShaderUnitRoundoff) +
                16 *
                    maxOf(1.0, abs(asBezier.bezier.control1.y), abs(asBezier.bezier.control2.y)) *
                    ShaderUnitRoundoff
        }
    val ascending = ramp.from < ramp.to

    return BackdropSampling { output ->
        val start = (if (verticalRamp) output.top else output.left).toDouble()
        val end = (if (verticalRamp) output.bottom else output.right).toDouble()
        val first = (start - anchorStart) / span
        val last = (end - anchorStart) / span
        val positionError = 4 * ShaderUnitRoundoff * maxOf(1.0, abs(start), abs(end))
        // Widen in x before solving for t. Small rounding differences in x can move t farther
        // near a stationary point, so a fixed response offset alone cannot cover that case.
        val inputError = positionError / abs(span.toDouble()) + 16 * ShaderUnitRoundoff
        val low = (minOf(first, last) - inputError).coerceIn(0.0, 1.0)
        val high = (maxOf(first, last) + inputError).coerceIn(0.0, 1.0)
        val weight =
            when {
                high == 0.0 -> if (ascending) 0.0 else 1.0
                low == 1.0 -> if (ascending) 1.0 else 0.0
                ascending ->
                    ((extrema?.maximumOn(low, high) ?: 1.0) + weightError).coerceAtMost(1.0)
                else ->
                    (1.0 - (extrema?.minimumOn(low, high) ?: 0.0) + weightError).coerceAtMost(1.0)
            }
        val intensity = minimum + (maximum - minimum) * weight
        val upperRadius =
            minOf(
                radiusLimit,
                (gridRadius * intensity * (1.0 + 8 * ShaderUnitRoundoff)).toFloat(),
            )
        val support = progressiveBlurKernelSupport(upperRadius) / gridScale
        if (vertical) Rect(output.left, output.top - support, output.right, output.bottom + support)
        else Rect(output.left - support, output.top, output.right + support, output.bottom)
    }
}

private const val ProgressiveBlurMaxRadius = 150f

internal fun progressiveBlurKernelSupport(radius: Float): Float {
    if (radius <= 0f) return 0f
    val tapCount = minOf(ceil(radius), ProgressiveBlurMaxRadius)
    // The shader emits the final odd tap by itself. A paired tap has its center at most
    // halfway between the two taps because the farther weight cannot exceed the nearer one.
    // Both cases include the final half-texel of bilinear support.
    return if (tapCount < ProgressiveBlurMaxRadius && tapCount % 2f == 1f) tapCount + 0.5f
    else tapCount
}

internal enum class ProgressiveBlurCurveSolver(private val parameterSolver: String? = null) {
    General,
    LinearX("  return x;"),
    // The default x axis has a derivative of at least 0.75 throughout the interval.
    DefaultX(
        """
  float t = x;
  for (int i = 0; i < 4; ++i) {
    float u = 1.0 - t;
    float derivative = 3.0 * (u * u * controls.x +
        2.0 * u * t * (controls.z - controls.x) + t * t * (1.0 - controls.z));
    t = clamp(t - (backdropCurveAxis(t, controls.x, controls.z) - x) / derivative, 0.0, 1.0);
  }
  return t;
""",
    );

    val verticalKey = "ProgressiveBlurVertical/$name"
    val horizontalKey = "ProgressiveBlurHorizontal/$name"

    val verticalShader: BuiltinRuntimeShader by lazy {
        BuiltinRuntimeShader(progressiveBlurShader(vertical = true, solver = this))
    }
    val horizontalShader: BuiltinRuntimeShader by lazy {
        BuiltinRuntimeShader(progressiveBlurShader(vertical = false, solver = this))
    }

    fun shaderSource(): String =
        parameterSolver?.let(::backdropCurveShader) ?: backdropCurveShader()
}

internal fun UnitCurve.progressiveBlurCurveSolver(): ProgressiveBlurCurveSolver {
    if (this !is CubicBezierResponse) return ProgressiveBlurCurveSolver.General
    val first = bezier.control1.x.toFloat()
    val second = bezier.control2.x.toFloat()
    return when (first) {
        bezier.control1.y.toFloat() if second == bezier.control2.y.toFloat() ->
            ProgressiveBlurCurveSolver.General

        1f / 3f if second == 2f / 3f -> ProgressiveBlurCurveSolver.LinearX
        DefaultBackdropCurveX1 if second == DefaultBackdropCurveX2 ->
            ProgressiveBlurCurveSolver.DefaultX

        else -> ProgressiveBlurCurveSolver.General
    }
}

/**
 * A separable Gaussian whose radius follows the shared ramp curve at each pixel. Intensity is
 * derived from the coordinate so both passes share the ramp without an extra shader input.
 * Successive Gaussian quotients replace per-tap exponentials while retaining paired sample
 * positions and kernel support. Each blurred pixel initializes the recurrence with two
 * exponentials. See
 * [Incremental Computation of the Gaussian](https://developer.nvidia.com/gpugems/gpugems3/part-vi-gpu-computing/chapter-40-incremental-computation-gaussian).
 */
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

${solver.shaderSource()}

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

/**
 * Asks the effects to cover what [ramp] reaches past the surface, on the side [edge] names.
 *
 * A mask fades over the same span, so masking requires that room independently of blur: without it
 * the layer would end at the surface, the mask would be clipped there, and the ramp's remaining
 * strength would show as a line along the edge.
 */
public fun BackdropEffectScope.coverRamp(ramp: BackdropRamp, edge: BackdropEdge) {
    val side = edge.side(layoutDirection)
    val thickness = if (side.isVertical) size.height else size.width
    if (!thickness.isFinite() || thickness <= 0f) return
    val axis =
        BackdropAxis(
            edge = side,
            occupied = 0f..thickness,
            content = 0f..thickness,
            density = density,
            fontScale = fontScale,
        )
    val span = ramp.span(axis)
    require(
        span.start.isFinite() && span.endInclusive.isFinite() && span.start <= span.endInclusive,
    ) {
        "Progressive blur ramp anchors must be finite and ordered"
    }
    cover(
        coveredInsets(
            side,
            pastContentSide = maxOf(0f, -span.start),
            pastFarSide = maxOf(0f, span.endInclusive - thickness),
        ),
    )
}

internal fun validateProgressiveBlur(radius: Float, ramp: BackdropRamp) {
    require(radius.isFinite() && radius >= 0f) {
        "Progressive blur radius must be finite and non-negative"
    }
    require(
        ramp.from.isFinite() && ramp.from >= 0f && ramp.to.isFinite() && ramp.to >= 0f,
    ) {
        "Progressive blur multipliers must be finite and non-negative"
    }
    require((radius * maxOf(ramp.from, ramp.to)).isFinite()) {
        "The effective progressive blur radius must remain finite"
    }
}

internal data class ProgressiveBlurGeometry(
    val side: BackdropSide,
    val start: Offset,
    val end: Offset,
    val coverage: BackdropInsets,
)

internal fun Density.progressiveBlurGeometry(
    size: Size,
    layoutDirection: LayoutDirection,
    edge: BackdropEdge,
    ramp: BackdropRamp,
): ProgressiveBlurGeometry? {
    val side = edge.side(layoutDirection)
    val thickness = if (side.isVertical) size.height else size.width
    if (!thickness.isFinite() || thickness <= 0f) return null
    val span = ramp.span(BackdropAxis(side, 0f..thickness, 0f..thickness, density, fontScale))
    require(
        span.start.isFinite() && span.endInclusive.isFinite() && span.start < span.endInclusive,
    ) {
        "Progressive blur ramp anchors must be finite and ordered"
    }
    // Freeze the resolved span so a custom anchor producer is evaluated once per operation.
    val resolved = ramp.copy(anchors = { span })
    val (start, end) = backdropRampEnds(resolved, edge, size, layoutDirection, Offset.Zero)
    require(
        start.x.isFinite() &&
            start.y.isFinite() &&
            end.x.isFinite() &&
            end.y.isFinite() &&
            start != end,
    ) {
        "Progressive blur ramp anchors must be finite and distinct"
    }
    return ProgressiveBlurGeometry(
        side,
        start,
        end,
        coveredInsets(side, maxOf(0f, -span.start), maxOf(0f, span.endInclusive - thickness)),
    )
}
