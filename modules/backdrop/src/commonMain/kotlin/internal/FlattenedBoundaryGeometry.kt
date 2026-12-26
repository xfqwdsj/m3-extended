package top.ltfan.m3x.backdrop.internal

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastIsFinite
import kotlin.math.abs
import kotlin.math.sign
import kotlin.math.sqrt
import top.ltfan.m3x.compose.shape.Contour
import top.ltfan.m3x.compose.shape.PathSegment
import top.ltfan.m3x.compose.shape.PathSegments
import top.ltfan.m3x.compose.shape.toFlattenedContour
import top.ltfan.math.distanceSquaredBetweenSegments

private const val CERTIFICATE_GROUP_SIZE = 8
private const val CERTIFICATE_INDEX_MINIMUM_SEGMENTS = 32

/**
 * A line approximation of a filled path boundary. Subdivision uses the caller’s flatness as its
 * tolerance in boundary-renderer local pixel coordinates.
 */
internal class FlattenedBoundaryGeometry
private constructor(
    internal val bounds: Rect,
    loops: List<PathSegments>?,
) {

    /** Four floats per segment: start x/y followed by end x/y. */
    internal val segments: FloatArray

    internal val segmentCount: Int
        get() = segments.size / 4

    /**
     * Normalized supporting lines for a single convex closed contour, or `null` when the flattened
     * boundary cannot prove that model. Four floats hold the outward normal x/y and a line point
     * x/y. Interior distance is then the largest negative half-plane distance.
     */
    internal val convexSupportLines: FloatArray? by
        lazy(LazyThreadSafetyMode.NONE) {
            if (!formsSingleClosedConvexContour()) return@lazy null
            val signs = normalSigns
            if (signs.any { it == 0f }) return@lazy null
            FloatArray(segmentCount * 4) { index ->
                val segment = index / 4
                val component = index % 4
                val offset = segment * 4
                when (component) {
                    0,
                    1 -> {
                        val dx = segments[offset + 2] - segments[offset]
                        val dy = segments[offset + 3] - segments[offset + 1]
                        val length = sqrt(dx * dx + dy * dy)
                        (if (component == 0) dy else -dx) / length * signs[segment]
                    }
                    2 -> segments[offset]
                    else -> segments[offset + 1]
                }
            }
        }

    internal val coordinateScale: Float =
        maxOf(1f, abs(bounds.left), abs(bounds.top), abs(bounds.right), abs(bounds.bottom))

    private fun certificateGroupBounds(): FloatArray? =
        if (segmentCount < CERTIFICATE_INDEX_MINIMUM_SEGMENTS) null
        else
            FloatArray((segmentCount + CERTIFICATE_GROUP_SIZE - 1) / CERTIFICATE_GROUP_SIZE * 4) {
                index ->
                val first = index / 4 * CERTIFICATE_GROUP_SIZE
                val component = index % 4
                var value = if (component < 2) Float.POSITIVE_INFINITY else Float.NEGATIVE_INFINITY
                for (segment in first until minOf(first + CERTIFICATE_GROUP_SIZE, segmentCount)) {
                    val offset = segment * 4
                    val a = segments[offset + component % 2]
                    val b = segments[offset + 2 + component % 2]
                    value = if (component < 2) minOf(value, a, b) else maxOf(value, a, b)
                }
                value
            }

    /** A nonzero value certifies the segment's outward normal for its full length. */
    internal val normalSigns: FloatArray by
        lazy(LazyThreadSafetyMode.NONE) {
            val signs = FloatArray(segmentCount)
            // Build the spatial index while producing the retained certificate.
            val groups = certificateGroupBounds()
            val tolerance = 9.5367432e-7 * coordinateScale.toDouble()
            val probe = maxOf(0.0001, tolerance * 4.0)
            val distanceLimit = tolerance * 2.0
            val distanceLimitSquared = distanceLimit * distanceLimit
            for (index in 0 until segmentCount) {
                val offset = index * 4
                val ax = segments[offset].toDouble()
                val ay = segments[offset + 1].toDouble()
                val bx = segments[offset + 2].toDouble()
                val by = segments[offset + 3].toDouble()
                val dx = bx - ax
                val dy = by - ay
                val length = sqrt(dx * dx + dy * dy)
                if (length <= 0.0) continue
                val normalX = dy / length
                val normalY = -dx / length
                val shiftedAx = ax + normalX * probe
                val shiftedAy = ay + normalY * probe
                val shiftedBx = bx + normalX * probe
                val shiftedBy = by + normalY * probe
                val touchesBoundary =
                    probeTouchesBoundary(
                        shiftedAx,
                        shiftedAy,
                        shiftedBx,
                        shiftedBy,
                        distanceLimit,
                        distanceLimitSquared,
                        groups,
                    )
                if (!touchesBoundary) {
                    val midpointX = (shiftedAx + shiftedBx) * 0.5
                    val midpointY = (shiftedAy + shiftedBy) * 0.5
                    signs[index] = if (contains(midpointX, midpointY, groups)) -1f else 1f
                }
            }
            signs
        }

    private fun probeTouchesBoundary(
        shiftedAx: Double,
        shiftedAy: Double,
        shiftedBx: Double,
        shiftedBy: Double,
        distanceLimit: Double,
        distanceLimitSquared: Double,
        groups: FloatArray?,
    ): Boolean {
        val minX = minOf(shiftedAx, shiftedBx) - distanceLimit
        val minY = minOf(shiftedAy, shiftedBy) - distanceLimit
        val maxX = maxOf(shiftedAx, shiftedBx) + distanceLimit
        val maxY = maxOf(shiftedAy, shiftedBy) + distanceLimit
        val groupCount = if (groups == null) 1 else groups.size / 4
        return (0 until groupCount).any { group ->
            val bound = group * 4
            if (
                groups != null &&
                    (groups[bound].toDouble() > maxX ||
                        groups[bound + 2].toDouble() < minX ||
                        groups[bound + 1].toDouble() > maxY ||
                        groups[bound + 3].toDouble() < minY)
            ) {
                return@any false
            }
            val first = if (groups == null) 0 else group * CERTIFICATE_GROUP_SIZE
            val last =
                if (groups == null) segmentCount
                else minOf(first + CERTIFICATE_GROUP_SIZE, segmentCount)
            (first until last).any { otherIndex ->
                val otherOffset = otherIndex * 4
                val cx = segments[otherOffset].toDouble()
                val cy = segments[otherOffset + 1].toDouble()
                val ex = segments[otherOffset + 2].toDouble()
                val ey = segments[otherOffset + 3].toDouble()
                if (
                    minOf(cx, ex) > maxX ||
                        maxOf(cx, ex) < minX ||
                        minOf(cy, ey) > maxY ||
                        maxOf(cy, ey) < minY
                ) {
                    return@any false
                }
                distanceSquaredBetweenSegments(
                    shiftedAx,
                    shiftedAy,
                    shiftedBx,
                    shiftedBy,
                    cx,
                    cy,
                    ex,
                    ey,
                ) <= distanceLimitSquared
            }
        }
    }

    internal fun contains(point: Offset): Boolean {
        var crossings = 0
        for (index in segments.indices step 4) {
            val x0 = segments[index]
            val y0 = segments[index + 1]
            val x1 = segments[index + 2]
            val y1 = segments[index + 3]
            if ((y0 > point.y) != (y1 > point.y)) {
                val crossingX = x0 + (point.y - y0) * (x1 - x0) / (y1 - y0)
                if (crossingX > point.x) {
                    crossings++
                }
            }
        }
        return crossings % 2 != 0
    }

    internal fun paddedConvexSupportLines(capacity: Int): FloatArray {
        require(capacity >= segmentCount)
        return FloatArray(capacity * 4).also { requireNotNull(convexSupportLines).copyInto(it) }
    }

    private fun contains(x: Double, y: Double, groups: FloatArray?): Boolean {
        var crossings = 0
        if (groups == null) {
            for (index in segments.indices step 4) {
                val x0 = segments[index].toDouble()
                val y0 = segments[index + 1].toDouble()
                val x1 = segments[index + 2].toDouble()
                val y1 = segments[index + 3].toDouble()
                if ((y0 > y) != (y1 > y)) {
                    val crossingX = x0 + (y - y0) * (x1 - x0) / (y1 - y0)
                    if (crossingX > x) crossings++
                }
            }
            return crossings % 2 != 0
        }
        for (group in 0 until groups.size / 4) {
            val bound = group * 4
            if (groups[bound + 1].toDouble() > y || groups[bound + 3].toDouble() <= y) continue
            val first = group * CERTIFICATE_GROUP_SIZE
            for (segment in first until minOf(first + CERTIFICATE_GROUP_SIZE, segmentCount)) {
                val index = segment * 4
                val x0 = segments[index].toDouble()
                val y0 = segments[index + 1].toDouble()
                val x1 = segments[index + 2].toDouble()
                val y1 = segments[index + 3].toDouble()
                if ((y0 > y) != (y1 > y)) {
                    val crossingX = x0 + (y - y0) * (x1 - x0) / (y1 - y0)
                    if (crossingX > x) crossings++
                }
            }
        }
        return crossings % 2 != 0
    }

    internal fun nearestBoundary(point: Offset, blendNormals: Boolean = false): Boundary {
        if (!blendNormals)
            convexSupportLines?.let {
                return nearestConvexBoundary(point, it)
            }
        var bestDistance = Float.POSITIVE_INFINITY
        var secondDistance = Float.POSITIVE_INFINITY
        var bestSign = 0f
        var bestNormal = Offset.Zero
        var bestPosition = Offset.Zero
        val coordinateScale = maxOf(coordinateScale, abs(point.x), abs(point.y))
        val tolerance = (8f * Float.fromBits(0x34000000)) * coordinateScale
        for (index in segments.indices step 4) {
            val start = Offset(segments[index], segments[index + 1])
            val end = Offset(segments[index + 2], segments[index + 3])
            val edge = end - start
            val lengthSquared = edge.x * edge.x + edge.y * edge.y
            if (lengthSquared == 0f) continue
            val relative = point - start
            val amount =
                ((relative.x * edge.x + relative.y * edge.y) / lengthSquared).fastCoerceIn(0f, 1f)
            val closest = start + edge * amount
            val delta = point - closest
            val distanceSquared = delta.x * delta.x + delta.y * delta.y
            val distance = sqrt(distanceSquared)
            if (distance < bestDistance - tolerance) {
                secondDistance = bestDistance
                if (blendNormals) bestSign = normalSigns[index / 4]
                bestDistance = distance
                bestNormal = Offset(edge.y, -edge.x) / sqrt(lengthSquared)
                bestPosition = closest
            } else if (distance < secondDistance) secondDistance = distance
        }
        val probeDistance = maxOf(0.0001f, tolerance * 4f)
        if (bestSign != 0f && coordinateScale <= this.coordinateScale) bestNormal *= bestSign
        else if (contains(bestPosition + bestNormal * probeDistance)) bestNormal = -bestNormal
        if (blendNormals && secondDistance - bestDistance < 1f) {
            var sum = Offset.Zero
            var total = 0f
            for (index in segments.indices step 4) {
                val a = Offset(segments[index], segments[index + 1])
                val ab = Offset(segments[index + 2], segments[index + 3]) - a
                val length = ab.getDistanceSquared()
                if (length == 0f) continue
                val delta = point - a
                val t = ((delta.x * ab.x + delta.y * ab.y) / length).fastCoerceIn(0f, 1f)
                val distance = (a + ab * t - point).getDistance()
                val u = (1f - (distance - bestDistance)).fastCoerceIn(0f, 1f)
                if (u == 0f) continue
                val weight = u * u * (3f - 2f * u)
                val candidate = Offset(ab.y, -ab.x) / sqrt(length)
                val direction =
                    normalSigns[index / 4].takeUnless { it == 0f }
                        ?: sign(candidate.x * bestNormal.x + candidate.y * bestNormal.y)
                sum += candidate * (direction * weight)
                total += weight
            }
            if (total > 0f) bestNormal = sum / total
        }
        return Boundary(
            bestDistance,
            bestNormal,
            bestPosition,
            if (contains(point)) -bestDistance else bestDistance,
        )
    }

    internal data class Boundary(
        val distance: Float,
        val outwardNormal: Offset,
        val position: Offset,
        val signedDistance: Float,
    )

    private fun formsSingleClosedConvexContour(): Boolean {
        if (segmentCount < 3) return false
        val tolerance = 9.5367432e-7 * coordinateScale
        var orientation = 0f
        var previousDx = 0f
        var previousDy = 0f
        for (segment in 0 until segmentCount) {
            val offset = segment * 4
            val nextOffset = ((segment + 1) % segmentCount) * 4
            if (
                abs(segments[offset + 2] - segments[nextOffset]) > tolerance ||
                    abs(segments[offset + 3] - segments[nextOffset + 1]) > tolerance
            ) {
                return false
            }
            val dx = segments[offset + 2] - segments[offset]
            val dy = segments[offset + 3] - segments[offset + 1]
            if (segment > 0) {
                val cross = previousDx * dy - previousDy * dx
                val scale = maxOf(1f, abs(previousDx), abs(previousDy), abs(dx), abs(dy))
                if (abs(cross) > tolerance * scale) {
                    val sign = if (cross > 0f) 1f else -1f
                    if (orientation != 0f && orientation != sign) return false
                    orientation = sign
                }
            }
            previousDx = dx
            previousDy = dy
        }
        val firstDx = segments[2] - segments[0]
        val firstDy = segments[3] - segments[1]
        val closingCross = previousDx * firstDy - previousDy * firstDx
        val closingScale = maxOf(1f, abs(previousDx), abs(previousDy), abs(firstDx), abs(firstDy))
        if (abs(closingCross) > tolerance * closingScale) {
            val sign = if (closingCross > 0f) 1f else -1f
            if (orientation != 0f && orientation != sign) return false
            orientation = sign
        }
        return orientation != 0f
    }

    private fun nearestConvexBoundary(point: Offset, lines: FloatArray): Boundary {
        val coordinateScale = maxOf(coordinateScale, abs(point.x), abs(point.y))
        val tolerance = (8f * Float.fromBits(0x34000000)) * coordinateScale
        var nearestDistance = Float.POSITIVE_INFINITY
        var nearestNormal = Offset.Zero
        var inside = true
        for (index in lines.indices step 4) {
            val nx = lines[index]
            val ny = lines[index + 1]
            val signed = (point.x - lines[index + 2]) * nx + (point.y - lines[index + 3]) * ny
            if (signed > tolerance) inside = false
            val distance = -signed
            if (distance < nearestDistance - tolerance) {
                nearestDistance = distance
                nearestNormal = Offset(nx, ny)
            }
        }
        if (!inside) return nearestFiniteSegmentBoundary(point)
        val distance = maxOf(0f, nearestDistance)
        return Boundary(
            distance = distance,
            outwardNormal = nearestNormal,
            position = point + nearestNormal * distance,
            signedDistance = -distance,
        )
    }

    private fun nearestFiniteSegmentBoundary(point: Offset): Boundary {
        var bestDistance = Float.POSITIVE_INFINITY
        var bestNormal = Offset.Zero
        var bestPosition = Offset.Zero
        val coordinateScale = maxOf(coordinateScale, abs(point.x), abs(point.y))
        val tolerance = (8f * Float.fromBits(0x34000000)) * coordinateScale
        for (index in segments.indices step 4) {
            val start = Offset(segments[index], segments[index + 1])
            val end = Offset(segments[index + 2], segments[index + 3])
            val edge = end - start
            val lengthSquared = edge.x * edge.x + edge.y * edge.y
            if (lengthSquared == 0f) continue
            val relative = point - start
            val amount =
                ((relative.x * edge.x + relative.y * edge.y) / lengthSquared).fastCoerceIn(0f, 1f)
            val closest = start + edge * amount
            val delta = point - closest
            val distanceSquared = delta.x * delta.x + delta.y * delta.y
            val distance = sqrt(distanceSquared)
            if (distance < bestDistance - tolerance) {
                bestDistance = distance
                bestNormal = Offset(edge.y, -edge.x) / sqrt(lengthSquared)
                bestPosition = closest
            }
        }
        val probeDistance = maxOf(0.0001f, tolerance * 4f)
        if (contains(bestPosition + bestNormal * probeDistance)) bestNormal = -bestNormal
        return Boundary(bestDistance, bestNormal, bestPosition, bestDistance)
    }

    init {
        var coordinates = FloatArray(64)
        var coordinateCount = 0
        require(
            bounds.left.fastIsFinite() &&
                bounds.top.fastIsFinite() &&
                bounds.right.fastIsFinite() &&
                bounds.bottom.fastIsFinite(),
        )
        fun add(x0: Float, y0: Float, x1: Float, y1: Float) {
            require(
                x0.fastIsFinite() && y0.fastIsFinite() && x1.fastIsFinite() && y1.fastIsFinite(),
            )
            if (x0 != x1 || y0 != y1) {
                if (coordinateCount + 4 > coordinates.size) {
                    coordinates = coordinates.copyOf(coordinates.size * 2)
                }
                coordinates[coordinateCount] = x0
                coordinates[coordinateCount + 1] = y0
                coordinates[coordinateCount + 2] = x1
                coordinates[coordinateCount + 3] = y1
                coordinateCount += 4
            }
        }

        loops.orEmpty().forEach { loop ->
            loop.forEach { segment ->
                if (segment is PathSegment.Line) {
                    add(
                        segment.start.x.toFloat(),
                        segment.start.y.toFloat(),
                        segment.end.x.toFloat(),
                        segment.end.y.toFloat(),
                    )
                }
            }
        }
        segments = coordinates.copyOf(coordinateCount)
    }

    internal companion object {
        internal fun fromPath(
            path: Path,
            flatness: Float = BoundaryFlatness,
        ): FlattenedBoundaryGeometry =
            FlattenedBoundaryGeometry(
                path.getBounds(),
                path.toFlattenedContour(flatness)?.loops,
            )

        internal fun fromContour(
            contour: Contour,
            flatness: Float = BoundaryFlatness,
        ): FlattenedBoundaryGeometry =
            FlattenedBoundaryGeometry(
                contour.conservativeBounds,
                contour.toFlattenedContour(flatness)?.loops,
            )
    }
}
