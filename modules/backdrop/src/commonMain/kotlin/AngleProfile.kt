package top.ltfan.m3x.backdrop

import androidx.compose.runtime.Immutable
import kotlin.math.abs
import top.ltfan.m3x.backdrop.internal.shaderUniformCapacity
import top.ltfan.math.Angle
import top.ltfan.math.AngleArc
import top.ltfan.math.AngularProfile
import top.ltfan.math.AngularResponse
import top.ltfan.math.CubicBezier
import top.ltfan.math.UnitCurve

/** A piecewise bevel-width response evaluated at physical outward-normal angles. */
@Immutable
public class AngleProfile internal constructor(private val profile: AngularProfile) {
    private val entries =
        profile.responses.let { declarations ->
            if (declarations.size < 2) declarations
            else {
                val seen = HashSet<AngleArc>()
                val first = declarations.indexOfLast { it.arc.isFull }.coerceAtLeast(0)
                declarations
                    .subList(first, declarations.size)
                    .asReversed()
                    .filter {
                        seen.add(it.arc)
                    }
                    .asReversed()
            }
        }

    /** Bounds the bevel-width multiplier from the profile’s effective declarations. */
    public val maximumResponse: Float =
        entries.fold(0.0) { maximum, entry -> maxOf(maximum, entry.from, entry.to) }.toFloat()

    internal val isConstant: Boolean =
        entries.isEmpty() ||
            (entries.size == 1 && entries[0].arc.isFull && entries[0].from == entries[0].to)

    internal val constantResponse: Float
        get() = entries.firstOrNull()?.from?.toFloat() ?: 0f

    internal val capacity: Int = if (isConstant) 0 else shaderUniformCapacity(entries.size)

    private val ranges = FloatArray(capacity * 2)
    private val values = FloatArray(capacity * 2)
    private val curves = FloatArray(capacity * 4)

    init {
        if (capacity > 0) {
            for ((index, entry) in entries.withIndex()) {
                entry.arc.writeShaderValues(ranges, index * 2)
                values[index * 2] = entry.from.toFloat()
                values[index * 2 + 1] = entry.to.toFloat()
                val curve = if (entry.from == entry.to) UnitCurve.Linear else entry.curve
                curve.writeShaderControls(curves, index * 4)
            }
        }
    }

    /** Evaluates the width multiplier at [angle]. Undefined angles return zero. */
    public fun evaluate(angle: Angle): Float = profile.evaluateFloat(angle, NormalAngleTolerance)

    /** Returns the profile with every arc shifted by [delta]. */
    public fun rotated(delta: Angle): AngleProfile = AngleProfile(profile.rotated(delta))

    /** Returns the profile reflected across the vertical screen axis. */
    public fun mirrored(): AngleProfile = AngleProfile(profile.reflected(ScreenAngle.Top))

    internal fun upload(shader: RuntimeShader, suffix: String = "") {
        if (capacity == 0) return
        shader.setIntUniform("activeAngleProfileCount$suffix", entries.size)
        shader.setFloatUniform("angleProfileRanges$suffix", ranges)
        shader.setFloatUniform("angleProfileValues$suffix", values)
        shader.setFloatUniform("angleProfileCurves$suffix", curves)
    }

    override fun equals(other: Any?): Boolean =
        this === other || (other is AngleProfile && profile == other.profile)

    override fun hashCode(): Int = profile.hashCode()

    override fun toString(): String = "AngleProfile(${profile.responses})"

    public companion object {
        /** Creates a profile with the same response at every angle. */
        public fun constant(value: Float): AngleProfile = angleProfile {
            response(AngleArc.Full, value)
        }
    }
}

/**
 * Builds ordered absolute-angle responses for an [AngleProfile].
 *
 * Later declarations replace earlier values in their interval.
 */
@BackdropRenderDsl
public class AngleProfileScope internal constructor() {
    private val entries = mutableListOf<AngularResponse>()

    /**
     * Declares the response over a directed arc. For a complete turn or longer, a direction uses
     * its first occurrence along the arc, so different endpoint values can leave a seam.
     *
     * @param range the closed directed arc to configure
     * @param fromValue the finite, non-negative response at the start of the arc
     * @param toValue the finite, non-negative response at the end of the arc
     * @param curve the shader-compatible interpolation for different endpoint values. Use
     *   [UnitCurve.Linear] or a response from [CubicBezier.asUnitCurve].
     * @throws IllegalArgumentException if a response endpoint is negative or non-finite, or if the
     *   sweep of a varying response exceeds the shader's finite single-precision range
     */
    public fun response(
        range: AngleArc,
        fromValue: Float,
        toValue: Float = fromValue,
        curve: UnitCurve = UnitCurve.Linear,
    ) {
        require(fromValue >= 0f && toValue >= 0f) { "Width responses must be non-negative" }
        require(fromValue == toValue || abs(range.sweep.radians) <= Float.MAX_VALUE) {
            "The sweep of a varying response must be representable in shader precision"
        }
        entries += AngularResponse(range, fromValue, toValue, curve)
    }

    /**
     * Declares the response over the clockwise arc from `start` to `end`.
     *
     * @param start the clockwise start of the arc
     * @param end the clockwise end of the arc
     * @param fromValue the finite, non-negative response at the start of the arc
     * @param toValue the finite, non-negative response at the end of the arc
     * @param curve the shader-compatible interpolation for different endpoint values. Use
     *   [UnitCurve.Linear] or a response from [CubicBezier.asUnitCurve].
     */
    public fun response(
        start: Angle,
        end: Angle,
        fromValue: Float,
        toValue: Float = fromValue,
        curve: UnitCurve = UnitCurve.Linear,
    ) {
        response(AngleArc.positiveBetween(start, end), fromValue, toValue, curve)
    }

    /**
     * Appends reflected copies of the declarations made before this call.
     *
     * @param axis the absolute angular axis to reflect around
     */
    public fun mirror(axis: Angle) {
        val count = entries.size
        for (index in 0 until count) {
            entries += entries[index].let { it.copy(arc = it.arc.reflected(axis)) }
        }
    }

    internal fun build(): AngleProfile = AngleProfile(AngularProfile(entries))
}

/**
 * Builds an immutable [AngleProfile] from ordered absolute-angle responses.
 *
 * @param block the declarations used to populate the profile
 * @return the configured profile
 * @throws IllegalArgumentException if an effective response with different endpoint values uses a
 *   curve other than [UnitCurve.Linear] or a response from [CubicBezier.asUnitCurve]
 */
public fun angleProfile(block: AngleProfileScope.() -> Unit): AngleProfile =
    AngleProfileScope().apply(block).build()

internal fun angleProfileShader(capacity: Int, suffix: String = ""): String =
    """
uniform int activeAngleProfileCount$suffix;
uniform float2 angleProfileRanges$suffix[$capacity];
uniform float2 angleProfileValues$suffix[$capacity];
uniform float4 angleProfileCurves$suffix[$capacity];

float angleProfileValue$suffix(float angle) {
  float result = 0.0;
  for (int i = 0; i < $capacity; ++i) {
    if (i >= activeAngleProfileCount$suffix) break;
    float progress = angleArcProgress(angle, angleProfileRanges$suffix[i]);
    if (progress < 0.0) continue;
    float2 values = angleProfileValues$suffix[i];
    result = mix(values.x, values.y, backdropCurve(progress, angleProfileCurves$suffix[i]));
  }
  return result;
}
"""
