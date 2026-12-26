package top.ltfan.m3x.backdrop.highlight

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf

/** Controls when a contour highlight or glass surface prepares a reusable signed distance field. */
public enum class HighlightSdfMode {
    /** Evaluate the contour on each draw. */
    Off,

    /** Prepare a field at the configured resolution after the first contour frame. */
    On,

    /**
     * Prepare a field when a complex contour has demonstrated reuse. Glass optics may use full
     * resolution.
     */
    Auto,

    /** Present an initial field, then refine to the configured resolution. */
    Progressive,
}

/** Selects the signed distance field preparation backend. */
public enum class HighlightSdfBackend {
    /** Select a backend according to the field's estimated preparation cost. */
    Auto,

    /** Bake distance and normals on a CPU worker. */
    Cpu,

    /** Use GPU baking where available, with contour rendering as the fallback. */
    Gpu,
}

/**
 * Signed distance field policy for contour highlights and freeform glass in this Compose subtree.
 */
@Immutable
public data class HighlightSdfSettings(
    public val mode: HighlightSdfMode = Auto,
    public val backend: HighlightSdfBackend = Auto,
)

/**
 * Supplies the signed distance field policy to Compose Backdrop renderers.
 *
 * [LocalHighlightPrecision] supplies the target resolution. Progressive mode doubles the target
 * sample spacing for its initial field.
 */
public val LocalHighlightSdfSettings: ProvidableCompositionLocal<HighlightSdfSettings> =
    compositionLocalOf {
        HighlightSdfSettings()
    }
