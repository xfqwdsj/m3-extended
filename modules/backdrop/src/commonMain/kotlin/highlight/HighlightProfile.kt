package top.ltfan.m3x.backdrop.highlight

import androidx.compose.runtime.Immutable
import top.ltfan.m3x.backdrop.shaderControls
import top.ltfan.math.CubicBezier
import top.ltfan.math.DifferentiableUnitCurve
import top.ltfan.math.UnitCurve
import top.ltfan.math.smoothstep
import top.ltfan.math.smoothstepDerivative

internal const val DefaultProfileX1 = 0.3f
internal const val DefaultProfileX2 = 0.75f

/**
 * Radial height profile for a contour bevel.
 *
 * The input is zero at the silhouette and one where the material reaches its full height.
 */
@Immutable
public sealed interface HighlightProfile {
    public fun transform(input: Float): Float

    /** The Hermite curve used by smooth radial highlight attenuation. */
    @Immutable
    public data object Smoothstep : HighlightProfile {
        override fun transform(input: Float): Float = smoothstep(input)
    }

    /**
     * Wraps a shader-compatible response as a radial bevel profile.
     *
     * @property curve Defines the height response using [UnitCurve.Linear] or a response from
     *   [CubicBezier.asUnitCurve].
     * @throws IllegalArgumentException if Backdrop cannot evaluate [curve] in its shaders
     */
    @Immutable
    public data class Curve(public val curve: UnitCurve) : HighlightProfile {
        internal val controls = curve.shaderControls()
        internal val differentiable: DifferentiableUnitCurve = curve as DifferentiableUnitCurve

        override fun transform(input: Float): Float = curve.transform(input)
    }

    public companion object {
        public val Default: HighlightProfile =
            Curve(CubicBezier.unit(DefaultProfileX1, .9f, DefaultProfileX2, 1f).asUnitCurve())
    }
}

internal val HighlightProfile.isSmoothstep: Boolean
    get() = this === HighlightProfile.Smoothstep

internal fun HighlightProfile.derivative(input: Float): Float {
    val value = input.coerceIn(0f, 1f)
    return when (this) {
        HighlightProfile.Smoothstep -> smoothstepDerivative(value)
        is HighlightProfile.Curve -> differentiable.slope(value)
    }
}
