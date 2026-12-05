package top.ltfan.m3x.backdrop.effects

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.util.fastCoerceIn
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import top.ltfan.m3x.backdrop.BackdropEdge
import top.ltfan.m3x.backdrop.BackdropImage
import top.ltfan.m3x.backdrop.BackdropImageScope
import top.ltfan.m3x.backdrop.BackdropPrimitiveInput
import top.ltfan.m3x.backdrop.BackdropRamp
import top.ltfan.m3x.backdrop.BackdropSampling
import top.ltfan.m3x.backdrop.RenderImageNode
import top.ltfan.m3x.backdrop.isRenderEffectSupported

/**
 * Approximates spatial blur by mixing adjacent uniformly blurred versions of the current image.
 * [levels] includes the unchanged, zero-radius input and must be at least two. Each other level
 * independently blurs that same input. The radii span zero to [radius] in surface pixels, extended
 * to the largest effective radius when a ramp endpoint exceeds one. Each branch records the bounds
 * of its positive weights within the requested output, with room for sampling.
 *
 * [ramp] shares its anchors, curve and coverage with [progressiveBlur]. Its [BackdropRamp.stops]
 * controls the initial curve sampling, independently of the number of blur levels. Level crossings
 * and plateau compaction determine the final gradient stop count. Adjacent levels use complementary
 * premultiplied weights, subject to color and render-target quantization. Blur can redistribute
 * source alpha; a separate alpha mask controls the resulting image's fade.
 *
 * Radius and ramp endpoint multipliers must be finite and non-negative, with a finite product.
 * Anchors must resolve to a finite increasing span. Unsupported render effects and zero radius
 * preserve the current image and request no coverage; radius, endpoint and level-count validation
 * still applies. Algorithm selection belongs to the caller.
 */
public fun BackdropImageScope.layeredProgressiveBlur(
    radius: Float,
    edge: BackdropEdge,
    ramp: BackdropRamp = BackdropRamp(),
    levels: Int = 8,
) {
    layeredProgressiveBlurImpl(radius, edge, ramp, levels, isRenderEffectSupported())
}

internal fun BackdropImageScope.layeredProgressiveBlurImpl(
    radius: Float,
    edge: BackdropEdge,
    ramp: BackdropRamp,
    levels: Int,
    supported: Boolean,
) {
    validateProgressiveBlur(radius, ramp)
    require(levels >= 2) { "Layered progressive blur needs at least two levels" }
    if (radius == 0f || !supported) return
    val geometry = density.progressiveBlurGeometry(size, layoutDirection, edge, ramp) ?: return
    effects { cover(geometry.coverage) }
    val original = current
    replace(
        image {
            drawPrimitive(
                layeredBlurNode(original, radius, ramp, levels, geometry),
                1f,
                BlendMode.SrcOver,
            )
        },
    )
}

internal fun layeredBlurNode(
    original: BackdropImage,
    radius: Float,
    ramp: BackdropRamp,
    levels: Int,
    geometry: ProgressiveBlurGeometry,
): RenderImageNode.Primitive<LayeredBlurPrimitive> {
    val peak = maxOf(1f, ramp.from, ramp.to)
    val normalized =
        if (peak == 1f) ramp else ramp.copy(from = ramp.from / peak, to = ramp.to / peak)
    val primitive =
        LayeredBlurPrimitive(radius * peak, normalized, levels, geometry.start, geometry.end)
    return RenderImageNode.Primitive(
        primitive,
        listOf(BackdropPrimitiveInput(original, BackdropSampling(primitive::requiredInput))),
    )
}

/**
 * Returns the surface-local region in which [level] can have a non-zero gradient weight. The
 * gradient keeps its endpoint value beyond the anchors, so endpoint-active levels extend to the
 * corresponding surface edge. The band is rounded out to the recording grid.
 */
internal fun layeredBlurBand(
    ramp: BackdropRamp,
    level: Int,
    levels: Int,
    start: Offset,
    end: Offset,
    surface: Rect,
): Rect? = layeredBlurBand(layeredBlurStops(ramp, levels), level, levels, start, end, surface)

internal fun layeredBlurBand(
    stops: List<Pair<Float, Float>>,
    level: Int,
    levels: Int,
    start: Offset,
    end: Offset,
    surface: Rect,
): Rect? {
    if (levels < 2 || level !in 0 until levels || surface.isEmpty) return null
    val vertical = start.x == end.x
    if (!vertical && start.y != end.y) return null
    if (stops.size < 2) return null
    val scale = levels - 1
    val lowerWeightBoundary = (level - 1f) / scale
    val upperWeightBoundary = (level + 1f) / scale
    var fromFraction = Float.POSITIVE_INFINITY
    var toFraction = Float.NEGATIVE_INFINITY
    for (index in 0 until stops.lastIndex) {
        val a = stops[index]
        val b = stops[index + 1]
        val minimumIntensity = minOf(a.second, b.second)
        val maximumIntensity = maxOf(a.second, b.second)
        if (minimumIntensity >= upperWeightBoundary || maximumIntensity <= lowerWeightBoundary)
            continue
        fromFraction = minOf(fromFraction, a.first)
        toFraction = maxOf(toFraction, b.first)
    }
    if (fromFraction > toFraction) return null
    val axisStart = if (vertical) start.y else start.x
    val axisEnd = if (vertical) end.y else end.x
    val first =
        if (fromFraction == 0f && layeredBlurWeight(stops.first().second, level, levels) > 0f) {
            if (axisStart <= axisEnd) Float.NEGATIVE_INFINITY else Float.POSITIVE_INFINITY
        } else {
            axisStart + (axisEnd - axisStart) * fromFraction
        }
    val second =
        if (toFraction == 1f && layeredBlurWeight(stops.last().second, level, levels) > 0f) {
            if (axisStart <= axisEnd) Float.POSITIVE_INFINITY else Float.NEGATIVE_INFINITY
        } else {
            axisStart + (axisEnd - axisStart) * toFraction
        }
    var low = minOf(first, second)
    var high = maxOf(first, second)
    if (low >= high) return null
    low = maxOf(surface.topOrLeft(vertical), floor(low))
    high = minOf(surface.bottomOrRight(vertical), ceil(high))
    if (low >= high) return null
    return if (vertical) {
        Rect(surface.left, low, surface.right, high)
    } else {
        Rect(low, surface.top, high, surface.bottom)
    }
}

private fun Rect.topOrLeft(vertical: Boolean): Float = if (vertical) top else left

private fun Rect.bottomOrRight(vertical: Boolean): Float = if (vertical) bottom else right

internal fun layeredBlurWeight(intensity: Float, level: Int, levels: Int): Float =
    (1f - abs(intensity * (levels - 1) - level)).fastCoerceIn(0f, 1f)

/** Inserts level crossings into the sampled ramp so interpolation only mixes adjacent levels. */
internal fun layeredBlurStops(ramp: BackdropRamp, levels: Int): List<Pair<Float, Float>> {
    val intensities = ramp.intensities()
    return buildList {
        for (index in 0 until intensities.lastIndex) {
            val from = intensities[index]
            val to = intensities[index + 1]
            if (index == 0 || from != to || from != intensities[index - 1]) {
                add(index.toFloat() / intensities.lastIndex to from)
            }
            if (from == to) continue
            val scale = levels - 1
            val first = floor(minOf(from, to) * scale).toInt() + 1
            val last = ceil(maxOf(from, to) * scale).toInt() - 1
            val crossings = if (from < to) first..last else last downTo first
            for (level in crossings) {
                val intensity = level.toFloat() / scale
                val fraction = (intensity - from) / (to - from)
                if (fraction > 0f && fraction < 1f) {
                    add((index + fraction) / intensities.lastIndex to intensity)
                }
            }
        }
        add(1f to intensities.last())
    }
}

/** Retains the stops in this level's support, the nearby zero weights, and the endpoints. */
internal fun layeredBlurColors(
    stops: List<Pair<Float, Float>>,
    level: Int,
    levels: Int,
    direction: Int = layeredBlurStopDirection(stops),
): List<Pair<Float, Color>> = buildList {
    val scale = levels - 1
    val center = (direction * level).toFloat()
    // Keep the zero-weight neighbors of each active band. A sampled ramp with several bands
    // can visit the same level more than once.
    val from =
        if (direction == 0) 0
        else stops.firstMatchingStop { direction * (it * scale) >= center - 1f } - 1
    val until =
        if (direction == 0) stops.lastIndex
        else stops.firstMatchingStop { direction * (it * scale) > center + 1f }
    fun weight(index: Int): Float = layeredBlurWeight(stops[index].second, level, levels)
    fun addStop(index: Int, alpha: Float) {
        add(stops[index].first to Color.White.copy(alpha = alpha))
    }
    addStop(0, weight(0))
    for (index in maxOf(1, from)..minOf(stops.lastIndex - 1, until)) {
        val alpha = weight(index)
        if (alpha != weight(index - 1) || alpha != weight(index + 1)) addStop(index, alpha)
    }
    addStop(stops.lastIndex, weight(stops.lastIndex))
}

internal fun layeredBlurStopDirection(stops: List<Pair<Float, Float>>): Int {
    val direction = if (stops.first().second <= stops.last().second) 1 else -1
    for (index in 1..stops.lastIndex) {
        if (direction * (stops[index].second - stops[index - 1].second) < 0f) return 0
    }
    return direction
}

private inline fun List<Pair<Float, Float>>.firstMatchingStop(matches: (Float) -> Boolean): Int {
    var low = 0
    var high = size
    while (low < high) {
        val mid = (low + high) ushr 1
        if (matches(this[mid].second)) high = mid else low = mid + 1
    }
    return low
}
