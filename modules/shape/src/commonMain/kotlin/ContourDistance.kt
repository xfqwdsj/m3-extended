package top.ltfan.m3x.compose.shape

import androidx.compose.ui.graphics.Path
import androidx.compose.ui.util.fastForEach
import top.ltfan.math.PolygonDistanceFieldBuilder
import top.ltfan.math.PolygonFillRule
import top.ltfan.math.SignedDistanceField
import top.ltfan.math.circleDistanceField

/**
 * Prepares distance to the supplied boundary segments, using the contour's non-zero winding rule
 * for the sign. The loops must trace the filled boundary.
 *
 * @param flatness maximum curve-to-segment deviation in local pixels.
 * @return null if the boundary has no measurable segments.
 * @throws IllegalArgumentException if [flatness] is negative or non-finite, or the requested
 *   tolerance exceeds the supported subdivision budget.
 */
public fun Contour.toSignedDistanceField(flatness: Float = Flatness): SignedDistanceField? {
    val circle = loops.singleOrNull()?.singleOrNull() as? PathSegment.Circle
    if (circle != null && circle.radius > 0.0) {
        requireFlatness(flatness)
        return circleDistanceField(
            circle.center.x.toFloat(),
            circle.center.y.toFloat(),
            circle.radius.toFloat(),
        )
    }
    val boundary = toFlattenedContour(flatness) ?: return null
    return boundary.distanceField(evenOdd = false)
}

/**
 * Prepares distance to the boundary of this path's filled region. Open subpaths use the same
 * implicit closure as filling.
 *
 * @param flatness maximum curve-to-segment deviation in local pixels.
 * @return null if the fill is empty or its boundary cannot be extracted.
 * @throws IllegalArgumentException if [flatness] is negative or non-finite, or the requested
 *   tolerance exceeds the supported subdivision budget.
 */
public fun Path.toSignedDistanceField(flatness: Float = Flatness): SignedDistanceField? {
    val boundary = flattenBoundary(flatness)
    return boundary.contour?.distanceField(boundary.evenOdd)
}

internal const val Flatness = .05f

private fun requireFlatness(flatness: Float) {
    require(flatness.isFinite() && flatness >= 0f) {
        "flatness must be finite and non-negative"
    }
}

private fun Contour.distanceField(evenOdd: Boolean): SignedDistanceField? {
    val builder = PolygonDistanceFieldBuilder()
    loops.fastForEach { loop ->
        loop.fastForEach { segment ->
            if (segment is PathSegment.Line) {
                builder.line(
                    segment.start.x.toFloat(),
                    segment.start.y.toFloat(),
                    segment.end.x.toFloat(),
                    segment.end.y.toFloat(),
                )
            }
        }
    }
    return builder.build(if (evenOdd) PolygonFillRule.EvenOdd else PolygonFillRule.NonZero)
}
