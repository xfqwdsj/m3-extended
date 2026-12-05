package top.ltfan.m3x.backdrop.highlight

import androidx.compose.runtime.Immutable

/** Selects how a contour integrates plane-reflection rays within each pixel. */
@Immutable
public enum class HighlightReflectionSampling {
    /** Traces reflected rays and projects their footprint onto the environment. */
    Projected,

    /** Integrates the changing bevel geometry and lighting across each pixel. */
    Integrated,
}
