package top.ltfan.m3x.compose.shape

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Size
import top.ltfan.m3x.compose.shape.PathSegment.Cubic

/**
 * Exact construction data for a single default G2 loop in the rectangle from (0, 0) to [size].
 * Producers supply the same unit curves they use to draw the loop. Physical radii are resolved
 * before constructing the boundary. Other curvature profiles use the contour segments directly.
 */
@Immutable
public sealed interface ContinuousBoundary {
    public val size: Size

    /** An end curve in the long-axis frame, with the short half-extent as its unit. */
    @Immutable
    public data class Capsule(override val size: Size, val curve: Cubic) : ContinuousBoundary

    /** Physical corners in perimeter order. Each half starts on its adjacent straight edge. */
    @Immutable
    public data class Rectangle(
        override val size: Size,
        val topLeft: Corner,
        val topRight: Corner,
        val bottomRight: Corner,
        val bottomLeft: Corner,
    ) : ContinuousBoundary

    /**
     * Both unit curves run toward the arc, with x along the edge toward the corner and y inward.
     * The origin is the projection of the nominal corner center onto the edge. [arcRadius] is
     * relative to [radius] in pixels. A zero [radius] denotes a sharp corner.
     */
    @Immutable
    public data class Corner(
        val radius: Float,
        val horizontal: Cubic,
        val vertical: Cubic,
        val arcRadius: Double,
    )
}
