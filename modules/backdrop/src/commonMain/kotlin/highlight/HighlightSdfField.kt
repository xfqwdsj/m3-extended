package top.ltfan.m3x.backdrop.highlight

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as ComposeRect
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import top.ltfan.m3x.backdrop.RuntimeShader
import top.ltfan.m3x.backdrop.internal.BoundaryGeometry
import top.ltfan.m3x.backdrop.internal.writeHalf

// Keep the storage, subpixel and gradient probes inside each tile's bilinear footprint.
private const val SdfBaseProbeOutset = 1f + .5f
private const val SdfGradientProbeOutset = 2f

private fun sdfPadding(divisor: Int, probeOutset: Float): Int =
    ceil(probeOutset / divisor + .5f).toInt()

private fun sdfTextureExtent(length: Int, divisor: Int, probeOutset: Float): Int =
    // The last probe also needs its right texel when it lands exactly on a texel center.
    sdfPadding(divisor, probeOutset) + floor((length + probeOutset) / divisor - .5f).toInt() + 2

internal class HighlightSdfLayout(
    outputs: List<IntRect>,
    val divisor: Int,
    maximumWidth: Float,
    variableWidth: Boolean = true,
    val optics: Boolean = false,
) {
    private val probeOutset = SdfBaseProbeOutset + if (variableWidth) SdfGradientProbeOutset else 0f

    internal class Tile(
        val output: IntRect,
        val offset: IntOffset,
        divisor: Int,
        probeOutset: Float,
    ) {
        private val padding = sdfPadding(divisor, probeOutset)
        val size =
            IntSize(
                sdfTextureExtent(output.width, divisor, probeOutset),
                sdfTextureExtent(output.height, divisor, probeOutset),
            )
        val origin =
            Offset(
                (output.left - padding * divisor).toFloat(),
                (output.top - padding * divisor).toFloat(),
            )
    }

    // EXTENDED_SRGB hardware targets support negative channels down to -0.5.
    val range = if (optics) 32768f else maximumWidth + 2f * divisor
    val tiles: List<Tile>
    val size: IntSize
    val bandTexels: Long

    init {
        val packing = mutableListOf<Tile>()
        val width = sdfTextureExtent(outputs.maxOf { it.width }, divisor, probeOutset)
        var x = 0
        var y = 0
        var rowHeight = 0
        var texels = 0L
        for (output in outputs) {
            val tileWidth = sdfTextureExtent(output.width, divisor, probeOutset)
            if (x > width - tileWidth) {
                x = 0
                y += rowHeight
                rowHeight = 0
            }
            val tile = Tile(output, IntOffset(x, y), divisor, probeOutset)
            packing += tile
            x += tileWidth
            rowHeight = maxOf(rowHeight, tile.size.height)
            texels += tileWidth.toLong() * tile.size.height
        }
        tiles = packing
        size = IntSize(width, y + rowHeight)
        bandTexels = texels
    }

    val fitsBudget: Boolean
        get() =
            size.width in 1..4096 &&
                size.height in 1..4096 &&
                size.width.toLong() * size.height <= 1_048_576L
}

/** One immutable field for all the tiles in a presentation. */
internal interface HighlightSdfField : AutoCloseable {
    val layout: HighlightSdfLayout

    /** Whether empty texels use alpha as an invalid sample marker. */
    val usesValidityMask: Boolean
        get() = false

    /** Binds the field and optionally constructs the effect that produces it at replay time. */
    fun bind(
        shader: RuntimeShader,
        index: Int,
        origin: Offset,
        inputBounds: ComposeRect?,
    ): RenderEffect?

    override fun close() {}
}

internal fun HighlightSdfLayout.bindTextureCoordinates(shader: RuntimeShader, index: Int) {
    val tile = tiles[index]
    shader.setFloatUniform(
        "sdfMap",
        tile.offset.x - tile.origin.x / divisor,
        tile.offset.y - tile.origin.y / divisor,
        1f / divisor,
        range,
    )
}

internal expect val highlightGpuSdfAvailable: Boolean

internal expect fun uploadHighlightSdf(
    layout: HighlightSdfLayout,
    pixels: IntArray,
): HighlightSdfField

internal expect suspend fun bakeHighlightGpuSdf(
    layout: HighlightSdfLayout,
    geometry: BoundaryGeometry,
    cache: HighlightSdfBakeShaderCache? = null,
): HighlightSdfField?

internal suspend fun bakeHighlightCpuSdf(
    layout: HighlightSdfLayout,
    geometry: BoundaryGeometry,
    cullFarSamples: Boolean = true,
): IntArray {
    val pixels = IntArray(layout.size.width * layout.size.height)
    val coroutine = currentCoroutineContext()
    val segments =
        if (cullFarSamples && !geometry.isAnalytic) geometry.cpuGeometry().segments else null
    for (tile in layout.tiles) {
        val candidates = segments?.let {
            candidateTexels(tile, layout.divisor, layout.range, geometry.coordinateScale, it)
        }
        for (y in 0 until tile.size.height) {
            coroutine.ensureActive()
            val py = tile.origin.y + (y + .5f) * layout.divisor
            var i = (y + tile.offset.y) * layout.size.width + tile.offset.x
            for (x in 0 until tile.size.width) {
                if (candidates != null && candidates[y * (tile.size.width + 1) + x] == 0) {
                    i++
                    continue
                }
                val px = tile.origin.x + (x + .5f) * layout.divisor
                (val outwardNormal, val signedDistance) = geometry.nearestBoundary(Offset(px, py))
                val r = encodeSdfChannel(signedDistance / layout.range)
                val g = encodeSdfChannel(outwardNormal.x)
                val b = encodeSdfChannel(outwardNormal.y)
                pixels[i++] = 0xff000000.toInt() or (r shl 16) or (g shl 8) or b
            }
        }
    }
    return pixels
}

private fun encodeSdfChannel(value: Float): Int =
    (128f + value.coerceIn(-1f, 1f) * 127f).roundToInt()

// Expanded segment AABBs cover the entire distance range, including the interpolation footprint.
private fun candidateTexels(
    tile: HighlightSdfLayout.Tile,
    divisor: Int,
    range: Float,
    coordinateScale: Float,
    segments: FloatArray,
): IntArray {
    val width = tile.size.width
    val height = tile.size.height
    val stride = width + 1
    val counts = IntArray(stride * (height + 1))
    val margin = range + maxOf(.001f, coordinateScale * .000002f)
    for (i in segments.indices step 4) {
        val x1 = segments[i]
        val y1 = segments[i + 1]
        val x2 = segments[i + 2]
        val y2 = segments[i + 3]
        val l =
            ceil((minOf(x1, x2) - margin - tile.origin.x) / divisor - .5f)
                .toInt()
                .coerceIn(0, width)
        val r =
            (floor((maxOf(x1, x2) + margin - tile.origin.x) / divisor - .5f) + 1f)
                .toInt()
                .coerceIn(
                    0,
                    width,
                )
        val t =
            ceil((minOf(y1, y2) - margin - tile.origin.y) / divisor - .5f)
                .toInt()
                .coerceIn(0, height)
        val b =
            (floor((maxOf(y1, y2) + margin - tile.origin.y) / divisor - .5f) + 1f)
                .toInt()
                .coerceIn(
                    0,
                    height,
                )
        if (l >= r || t >= b) continue
        counts[t * stride + l]++
        counts[t * stride + r]--
        counts[b * stride + l]--
        counts[b * stride + r]++
    }
    for (y in 0 until height) {
        var row = 0
        for (x in 0 until width) {
            val i = y * stride + x
            row += counts[i]
            counts[i] = row + if (y == 0) 0 else counts[i - stride]
        }
    }
    return counts
}

internal expect val supportsOpticalGpuField: Boolean

internal expect fun uploadOpticalSdf(
    layout: HighlightSdfLayout,
    pixels: ByteArray,
): HighlightSdfField

/** The lens and the displaced ring need a signed sample even away from the contour band. */
internal suspend fun bakeOpticalCpuSdf(
    layout: HighlightSdfLayout,
    geometry: BoundaryGeometry,
): ByteArray {
    val tile = layout.tiles.single()
    val pixels = ByteArray(tile.size.width * tile.size.height * 8)
    val coroutine = currentCoroutineContext()
    val path = geometry.cpuGeometry()
    var i = 0
    for (y in 0 until tile.size.height) {
        coroutine.ensureActive()
        val py = tile.origin.y + (y + .5f) * layout.divisor
        for (x in 0 until tile.size.width) {
            val px = tile.origin.x + (x + .5f) * layout.divisor
            (val outwardNormal, val signedDistance) =
                path.nearestBoundary(Offset(px, py), blendNormals = true)
            pixels.writeHalf(i, signedDistance / layout.range)
            pixels.writeHalf(i + 2, outwardNormal.x * .5f)
            pixels.writeHalf(i + 4, outwardNormal.y * .5f)
            pixels.writeHalf(i + 6, 1f)
            i += 8
        }
    }
    return pixels
}
