package top.ltfan.m3x.backdrop.internal

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.abs
import kotlin.math.sqrt
import top.ltfan.m3x.backdrop.BackdropSampling
import top.ltfan.math.roundedRectangleDistance

private const val BILINEAR_TEXEL_RADIUS = 0.5f

/** Returns a conservative analytic input envelope, including the bilinear texel footprint. */
internal fun lensSampling(
    size: Size,
    cornerRadii: FloatArray,
    height: Float,
    amount: Float,
    dispersion: Boolean,
): BackdropSampling = BackdropSampling { output ->
    val halfWidth = size.width * 0.5f
    val halfHeight = size.height * 0.5f
    if (halfWidth <= 0f || halfHeight <= 0f) {
        return@BackdropSampling output
    }

    val maximumSdf = maximumInteriorSdf(output, halfWidth, halfHeight, cornerRadii)
    if (maximumSdf != null) {
        // Each quadrant's rounded-rectangle SDF is convex, so its maximum is bounded by the
        // values at the corners of the output rectangle clipped to that quadrant.
        if (maximumSdf <= -height) return@BackdropSampling output
        val t = 1f + maximumSdf / height
        val activeAmount = amount * (1f - sqrt(1f - t * t))
        return@BackdropSampling bounds(output, size, activeAmount, dispersion)
    }

    bounds(output, size, amount, dispersion)
}

/** Contour normals may face any direction, including towards a hole in the surface. */
internal fun contourLensSampling(
    size: Size,
    contourRegions: List<Rect>,
    safeInterior: Rect,
    height: Float,
    amount: Float,
    dispersion: Boolean,
    coordinateScale: Float,
): BackdropSampling {
    // Candidate regions bound the same segments as the shader. Expand for its distance
    // arithmetic before looking for the output pixels that can select each segment.
    val margin = height + maxOf(.001f, coordinateScale * .000004f)
    val activeRegions = contourRegions.map { it.inflate(margin) }
    val halfWidth = size.width / 2f
    val halfHeight = size.height / 2f
    val displacement = abs(amount)
    return BackdropSampling { output ->
        if (safeInterior.strictlyContains(output)) return@BackdropSampling output
        var left = output.left
        var top = output.top
        var right = output.right
        var bottom = output.bottom
        for (region in activeRegions) {
            val active = output.intersect(region)
            if (active.isEmpty || safeInterior.strictlyContains(active)) continue
            val support =
                if (dispersion) {
                    val x =
                        maxOf(abs(active.left - halfWidth), abs(active.right - halfWidth)) /
                            halfWidth
                    val y =
                        maxOf(abs(active.top - halfHeight), abs(active.bottom - halfHeight)) /
                            halfHeight
                    displacement * (1f + x * y) + BILINEAR_TEXEL_RADIUS
                } else {
                    displacement + BILINEAR_TEXEL_RADIUS
                }
            left = minOf(left, active.left - support)
            top = minOf(top, active.top - support)
            right = maxOf(right, active.right + support)
            bottom = maxOf(bottom, active.bottom + support)
        }
        Rect(left, top, right, bottom)
    }
}

private fun Rect.strictlyContains(other: Rect): Boolean =
    other.left > left && other.top > top && other.right < right && other.bottom < bottom

private fun bounds(output: Rect, size: Size, amount: Float, dispersion: Boolean): Rect {
    if (amount == 0f) return output

    val halfWidth = size.width * 0.5f
    val halfHeight = size.height * 0.5f
    val centeredLeft = output.left - halfWidth
    val centeredRight = output.right - halfWidth
    val centeredTop = output.top - halfHeight
    val centeredBottom = output.bottom - halfHeight
    val maxX = maxOf(abs(centeredLeft), abs(centeredRight)) / halfWidth
    val maxY = maxOf(abs(centeredTop), abs(centeredBottom)) / halfHeight
    val maxIntensity = if (dispersion) maxX * maxY else 0f
    val main = abs(amount) * (1f + maxIntensity)
    val opposite = abs(amount) * maxOf(0f, maxIntensity - 1f)
    val inward = if (amount > 0f) main else opposite
    val outward = if (amount > 0f) opposite else main

    val (leftOutset, rightOutset) = axisOutsets(centeredLeft, centeredRight, inward, outward)
    val (topOutset, bottomOutset) = axisOutsets(centeredTop, centeredBottom, inward, outward)
    return Rect(
        output.left - leftOutset - BILINEAR_TEXEL_RADIUS,
        output.top - topOutset - BILINEAR_TEXEL_RADIUS,
        output.right + rightOutset + BILINEAR_TEXEL_RADIUS,
        output.bottom + bottomOutset + BILINEAR_TEXEL_RADIUS,
    )
}

internal fun maximumInteriorSdf(
    output: Rect,
    halfWidth: Float,
    halfHeight: Float,
    radii: FloatArray,
): Float? {
    var maximum = Float.NEGATIVE_INFINITY
    for (rightHalf in 0 until 2) {
        val rightSide = rightHalf == 1
        val left = if (rightSide) maxOf(output.left, halfWidth) else output.left
        val right = if (rightSide) output.right else minOf(output.right, halfWidth)
        if (left > right) continue
        for (bottomHalf in 0 until 2) {
            val bottomSide = bottomHalf == 1
            val top = if (bottomSide) maxOf(output.top, halfHeight) else output.top
            val bottom = if (bottomSide) output.bottom else minOf(output.bottom, halfHeight)
            if (top > bottom) continue
            val radiusIndex =
                when {
                    rightSide && bottomSide -> 2
                    rightSide -> 1
                    bottomSide -> 3
                    else -> 0
                }
            val radius = radii[radiusIndex]
            val topLeft =
                roundedRectangleDistance(
                    left - halfWidth,
                    top - halfHeight,
                    halfWidth,
                    halfHeight,
                    radius,
                )
            val topRight =
                roundedRectangleDistance(
                    right - halfWidth,
                    top - halfHeight,
                    halfWidth,
                    halfHeight,
                    radius,
                )
            val bottomLeft =
                roundedRectangleDistance(
                    left - halfWidth,
                    bottom - halfHeight,
                    halfWidth,
                    halfHeight,
                    radius,
                )
            val bottomRight =
                roundedRectangleDistance(
                    right - halfWidth,
                    bottom - halfHeight,
                    halfWidth,
                    halfHeight,
                    radius,
                )
            if (topLeft > 0f || topRight > 0f || bottomLeft > 0f || bottomRight > 0f) return null
            maximum =
                maxOf(maximum, maxOf(maxOf(topLeft, topRight), maxOf(bottomLeft, bottomRight)))
        }
    }
    return if (maximum.isFinite()) maximum else null
}

private fun axisOutsets(min: Float, max: Float, inward: Float, outward: Float): Pair<Float, Float> =
    when {
        min >= 0f -> inward to outward
        max <= 0f -> outward to inward
        else -> maxOf(outward, inward + min, 0f) to maxOf(outward, inward - max, 0f)
    }
