package top.ltfan.m3x.backdrop.highlight

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf

private const val MaximumSdfResolutionDivisor = 16_384
private const val MaximumIntegrationSamples = 64

/**
 * Numeric precision for contour highlights.
 *
 * @property contourFlatness Controls subdivision of curved boundaries in local output pixels.
 * @property sdfResolutionDivisor Sets the output pixels covered by one signed distance field texel
 *   along each axis. A divisor of one requests full resolution.
 * @property edgeSamples Sets the number of integration samples for narrow bevels and pixels near
 *   either edge of a bevel.
 * @property interiorSamples Sets the number of integration samples for pixels fully covered by a
 *   bevel at least four pixels wide.
 * @throws IllegalArgumentException if flatness is negative or non-finite, the divisor falls outside
 *   `1..16384`, or a sample count falls outside `1..64`.
 */
@Immutable
public data class HighlightPrecision(
    public val contourFlatness: Float = HighlightFlatness,
    public val sdfResolutionDivisor: Int = 2,
    public val edgeSamples: Int = 4,
    public val interiorSamples: Int = 1,
) {
    init {
        require(contourFlatness.isFinite() && contourFlatness >= 0f) {
            "Contour flatness must be finite and non-negative"
        }
        require(sdfResolutionDivisor in 1..MaximumSdfResolutionDivisor) {
            "SDF resolution divisor must be within 1..$MaximumSdfResolutionDivisor"
        }
        require(
            edgeSamples in 1..MaximumIntegrationSamples &&
                interiorSamples in 1..MaximumIntegrationSamples,
        ) {
            "Integration sample counts must be within 1..$MaximumIntegrationSamples"
        }
    }

    internal companion object {
        val Default = HighlightPrecision()
    }
}

/**
 * Supplies numeric contour precision to Compose Backdrop renderers.
 *
 * The field is prepared according to [LocalHighlightSdfSettings]. Existing field budgets still
 * apply, and rendering uses the direct contour path when a field is unavailable. Field resolution
 * sets the sample spacing. Contour highlights use eight-bit channels. Glass optics use a signed
 * floating-point field. With the default divisor, automatic glass preparation prefers full
 * resolution when it fits.
 */
public val LocalHighlightPrecision: ProvidableCompositionLocal<HighlightPrecision> =
    compositionLocalOf {
        HighlightPrecision.Default
    }
