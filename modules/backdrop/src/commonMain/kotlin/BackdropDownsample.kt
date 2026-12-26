package top.ltfan.m3x.backdrop

import androidx.compose.runtime.Immutable

/** Resolution of the source pyramid. Geometry and the completed surface stay in output pixels. */
@Immutable
public sealed interface BackdropDownsample {
    /** Use one source texel per output pixel. */
    public data object Full : BackdropDownsample

    /** Target 50 samples per density unit along the limiting side, bounded to 25–50 percent. */
    public data object Adaptive : BackdropDownsample

    /** A linear fraction of the source width and height, from one eighth to full resolution. */
    public data class Fixed(public val scale: Float) : BackdropDownsample {
        init {
            require(scale in .125f..1f)
        }
    }
}

internal fun BackdropDownsample.scaleFor(minimumDimensionDp: Float): Float =
    when (this) {
        BackdropDownsample.Full -> 1f
        BackdropDownsample.Adaptive ->
            if (minimumDimensionDp.isFinite() && minimumDimensionDp > 0f)
                (50f / minimumDimensionDp).coerceIn(.25f, .5f)
            else .5f
        is BackdropDownsample.Fixed -> scale
    }
