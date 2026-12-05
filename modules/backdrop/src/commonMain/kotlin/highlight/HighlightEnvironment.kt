package top.ltfan.m3x.backdrop.highlight

import androidx.compose.runtime.Immutable

/** Describes the geometry used for contour environment reflection. */
@Immutable
public enum class HighlightEnvironment {
    /** Selects shading from explicit lights alone. */
    None,

    /** Models the supplied backdrop image as the original source plane. */
    Plane,

    /** Models the supplied backdrop image as a band of parallel light. */
    ParallelLightBand,
}
