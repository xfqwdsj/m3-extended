package top.ltfan.m3x.backdrop.effects

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import kotlin.math.ceil
import kotlin.math.floor

/** A cropped tile and the virtual origin of its complete level in atlas coordinates. */
internal data class MipTile(val bounds: IntRect, val level: IntRect)

internal fun List<MipTile>.atlasSize(): IntSize =
    IntSize(maxOf { it.bounds.right }, maxOf { it.bounds.bottom })

/** Keep the original texel grid, including both neighbors of fractional level coordinates. */
internal fun packMipAtlas(
    chain: List<IntSize>,
    first: Int,
    reads: Rect?,
    output: IntSize,
): List<MipTile> {
    val base = chain.first()
    val levels = chain.drop(first)
    val crops = levels.map { size ->
        if (reads == null) IntRect(IntOffset.Zero, size)
        else {
            val x = size.width.toDouble() / base.width
            val y = size.height.toDouble() / base.height
            IntRect(
                (floor(reads.left * x).toInt() - 1).coerceIn(0, size.width - 1),
                (floor(reads.top * y).toInt() - 1).coerceIn(0, size.height - 1),
                (ceil(reads.right * x).toInt() + 1).coerceIn(1, size.width),
                (ceil(reads.bottom * y).toInt() + 1).coerceIn(1, size.height),
            )
        }
    }
    fun layout(row: Boolean): List<MipTile> {
        var cursor = 0
        return crops.mapIndexed { index, crop ->
            val origin =
                when {
                    index == 0 -> IntOffset.Zero
                    row -> IntOffset(cursor, crops.first().height)
                    else -> IntOffset(crops.first().width, cursor)
                }
            if (index > 0) cursor += if (row) crop.width else crop.height
            MipTile(IntRect(origin, crop.size), IntRect(origin - crop.topLeft, levels[index]))
        }
    }
    fun area(size: IntSize, minimum: IntSize): Long =
        maxOf(size.width, minimum.width).toLong() * maxOf(size.height, minimum.height)
    return listOf(layout(true), layout(false))
        .minWith(
            compareBy({ area(it.atlasSize(), output) }, { area(it.atlasSize(), IntSize.Zero) }),
        )
}

/** Propagate each gather footprint to the previous grid, retaining odd-size texel phases. */
internal fun mipProducerRegions(chain: List<IntSize>, tiles: List<MipTile>): List<IntRect> {
    val regions = MutableList(chain.size) { IntRect.Zero }
    tiles.forEachIndexed { i, (val bounds, val level) ->
        regions[chain.size - tiles.size + i] = bounds.translate(-level.topLeft)
    }
    for (i in chain.lastIndex downTo 1) {
        (val left, val top, val right, val bottom) = regions[i]
        val input = chain[i - 1]
        val dx = input.width.toDouble() / chain[i].width
        val dy = input.height.toDouble() / chain[i].height
        val radius = Mip13TapOuterOffset - .5
        fun start(edge: Int, ratio: Double) =
            floor((edge - radius) * ratio - .5).toInt().coerceAtLeast(0)
        fun end(edge: Int, ratio: Double, limit: Int) =
            ceil((edge + radius) * ratio + .5).toInt().coerceAtMost(limit)
        val gather =
            IntRect(
                start(left, dx),
                start(top, dy),
                end(right, dx, input.width),
                end(bottom, dy, input.height),
            )
        val direct = regions[i - 1]
        regions[i - 1] =
            if (direct.isEmpty) gather
            else
                IntRect(
                    minOf(direct.left, gather.left),
                    minOf(direct.top, gather.top),
                    maxOf(direct.right, gather.right),
                    maxOf(direct.bottom, gather.bottom),
                )
    }
    return regions
}
