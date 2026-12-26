package top.ltfan.m3x.backdrop.highlight

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.util.fastCoerceIn
import kotlin.math.ceil
import kotlin.math.floor

/** Plans a full-surface tile or four disjoint bands around the certified transparent interior. */
internal class HighlightTiles {
    private val tiles = arrayOfNulls<IntRect>(4)
    var count: Int = 0
        private set

    operator fun get(index: Int): IntRect = requireNotNull(tiles[index])

    fun prepare(
        size: IntSize,
        singleTilePixelBudget: Int,
        empty: Rect,
        maximumBandWidth: Float,
    ) {
        count = 0
        if (size.width <= 0 || size.height <= 0) return
        // One tile avoids duplicating the effect chain across narrow contour bands while its
        // full-surface fragment cost remains bounded.
        if (size.width.toLong() * size.height <= singleTilePixelBudget) {
            add(0, 0, size.width, size.height)
            return
        }
        val margin = maximumBandWidth + maxOf(.0001f, maximumBandWidth * .000001f) + .5f
        // Rounding inward keeps every omitted pixel footprint within the transparent certificate.
        val left = ceil(empty.left + margin).toInt().fastCoerceIn(0, size.width)
        val top = ceil(empty.top + margin).toInt().fastCoerceIn(0, size.height)
        val right = floor(empty.right - margin).toInt().fastCoerceIn(0, size.width)
        val bottom = floor(empty.bottom - margin).toInt().fastCoerceIn(0, size.height)
        if (empty.isEmpty || left >= right || top >= bottom) {
            add(0, 0, size.width, size.height)
            return
        }
        add(0, 0, size.width, top)
        add(0, bottom, size.width, size.height)
        add(0, top, left, bottom)
        add(right, top, size.width, bottom)
    }

    private fun add(left: Int, top: Int, right: Int, bottom: Int) {
        if (left >= right || top >= bottom) return
        val previous = tiles[count]
        if (
            previous == null ||
                previous.left != left ||
                previous.top != top ||
                previous.right != right ||
                previous.bottom != bottom
        ) {
            tiles[count] = IntRect(left, top, right, bottom)
        }
        count++
    }
}

/** Pixel-area limit where fixed-band and light-band effects use one full-surface tile. */
internal const val HighlightCompactSingleTilePixelBudget = 512 * 512

/** Pixel-area limit where contours without light-band integration use one full-surface tile. */
internal const val HighlightContourSingleTilePixelBudget = 1024 * 512
