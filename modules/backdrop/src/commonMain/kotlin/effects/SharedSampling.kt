package top.ltfan.m3x.backdrop.effects

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.floor
import top.ltfan.m3x.backdrop.internal.MipReplay

/** A recorded input can outlive any one receiver. The last reader releases its backing. */
internal class SharedRecordings<K, V : Any>(private val release: (V) -> Unit) {
    private class Entry<V>(val value: V, var readers: Int)

    private val entries = mutableMapOf<K, Entry<V>>()

    val size
        get() = entries.size

    fun find(compatible: (K) -> Boolean): K? = entries.keys.firstOrNull(compatible)

    fun acquire(key: K, create: () -> V): Lease<V> {
        val entry = entries.getOrPut(key) { Entry(create(), 0) }
        entry.readers++
        return Lease(entry.value) {
            if (--entry.readers == 0) {
                entries.remove(key)
                release(entry.value)
            }
        }
    }

    class Lease<V>(val value: V, private var dispose: (() -> Unit)?) : AutoCloseable {
        override fun close() {
            val action = dispose ?: return
            dispose = null
            action()
        }
    }
}

/** Exact source pixels and level phase, independent of a receiver's local coordinate origin. */
internal data class SamplingGrid(
    val layer: GraphicsLayer,
    val context: GraphicsContext,
    val epoch: Int,
    val bounds: Rect,
    val window: IntRect,
    val matte: MipMatte?,
    val clamp: Boolean,
    val span: MipLevelSpan,
    val density: Float,
    val fontScale: Float,
    val direction: LayoutDirection,
    val replay: MipReplay?,
    val revision: Long,
    val scale: Float = 1f,
    val stack: List<SamplingLayer>? = null,
) {
    fun covers(other: SamplingGrid): Boolean =
        ((matte == null && scale == 1f) || window == other.window) &&
            copy(window = other.window, span = other.span) == other &&
            coversSamplingWindow(window, span, other.window, other.span)

    fun draw(scope: DrawScope, storage: IntRect) {
        with(scope) {
            translate(
                (storage.left - window.left).toFloat(),
                (storage.top - window.top).toFloat(),
            ) {
                clipRect(bounds.left, bounds.top, bounds.right, bounds.bottom) {
                    drawLayer(layer)
                    stack?.forEach { drawLayer(it.layer) }
                }
            }
        }
    }

    fun texels(): Rect =
        if (clamp)
            bounds
                .translate(-window.left.toFloat(), -window.top.toFloat())
                .intersect(
                    Rect(0f, 0f, window.width.toFloat(), window.height.toFloat()),
                )
        else Rect(0f, 0f, window.width.toFloat(), window.height.toFloat())
}

/** Replay snapshots follow the revision of each layer independently. */
internal data class SamplingLayer(val layer: GraphicsLayer, val revision: Long)

internal data class SamplingSource(
    val recordings: SharedRecordings<SamplingGrid, BackdropMipPyramid>,
    val layer: GraphicsLayer,
    val bounds: Rect,
    val offset: IntOffset,
    val mode: TileMode,
    val epoch: Int,
    val revision: Long,
    val fraction: Offset = Offset.Zero,
    val stack: List<SamplingLayer>? = null,
)

/** Fractional translation, rotation and perspective require reconstruction before filtering. */
internal fun Matrix.pixelTranslation(): IntOffset? {
    val x = this[3, 0]
    val y = this[3, 1]
    if (x != floor(x) || y != floor(y) || x.toInt().toFloat() != x || y.toInt().toFloat() != y)
        return null
    if (
        this[0, 0] != 1f ||
            this[1, 1] != 1f ||
            this[0, 1] != 0f ||
            this[1, 0] != 0f ||
            this[0, 3] != 0f ||
            this[1, 3] != 0f ||
            this[3, 3] != 1f
    )
        return null
    return IntOffset(x.toInt(), y.toInt())
}

/**
 * Share a previously built region only when every level retains its texel phase. Odd sizes change
 * the ratio of successive grids. The support margin protects against differences in clamping at a
 * smaller window's edges.
 */
internal fun coversSamplingWindow(
    existing: IntRect,
    available: MipLevelSpan,
    requested: IntRect,
    required: MipLevelSpan,
): Boolean {
    if (available.first > required.first || available.last != required.last) return false
    val delta = requested.topLeft - existing.topLeft
    val reads = required.reads?.translate(delta.x.toFloat(), delta.y.toFloat())
    if (available.reads != null && (reads == null || available.reads.intersect(reads) != reads))
        return false
    if (existing == requested) return true
    if (required.reads == null || existing.intersect(requested) != requested) return false
    if (required.last !in 0..14) return false
    val step = 1 shl required.last
    fun aligned(a: Int, b: Int, offset: Int) =
        (a == b && offset == 0) || (a % step == 0 && b % step == 0 && offset % step == 0)
    if (
        !aligned(existing.width, requested.width, delta.x) ||
            !aligned(existing.height, requested.height, delta.y)
    )
        return false
    (val left, val top, val right, val bottom) = required.reads.inflate(4.5f * (step - 1))
    return left >= 0 && top >= 0 && right <= requested.width && bottom <= requested.height
}

/**
 * Anchor each mip texel to the source. Only an integral source stride preserves the phase of the
 * last level across changes of the backing size.
 */
internal fun samplingStride(last: Int, scale: Float): Int? {
    if (last !in 0..14) return null
    val stride = (1 shl last) / scale
    return stride.toInt().takeIf { it in 1..16384 && it * scale == (1 shl last).toFloat() }
}

/** Grow only across an exceeded edge. Trim history on large moves or after shrinking. */
internal fun samplingWindow(request: IntRect, previous: IntRect?, step: Int): IntRect {
    fun down(value: Int) = value.floorDiv(step) * step
    fun up(value: Int) = -down(-value)
    val aligned =
        IntRect(down(request.left), down(request.top), up(request.right), up(request.bottom))
    if (previous == null) return aligned
    val left = minOf(previous.left, aligned.left)
    val top = minOf(previous.top, aligned.top)
    val right = maxOf(previous.right, aligned.right)
    val bottom = maxOf(previous.bottom, aligned.bottom)
    fun limit(length: Int) = length + maxOf(step, down(length / 2))
    val width = limit(aligned.width)
    val height = limit(aligned.height)
    if (right - left > width || bottom - top > height) return aligned
    fun margin(length: Int) = maxOf(step, down(length / 14))
    return IntRect(
        if (left < previous.left) maxOf(right - width, left - margin(aligned.width)) else left,
        if (top < previous.top) maxOf(bottom - height, top - margin(aligned.height)) else top,
        if (right > previous.right) minOf(left + width, right + margin(aligned.width)) else right,
        if (bottom > previous.bottom) minOf(top + height, bottom + margin(aligned.height))
        else bottom,
    )
}
