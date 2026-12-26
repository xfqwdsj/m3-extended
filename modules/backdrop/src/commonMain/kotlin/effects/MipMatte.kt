package top.ltfan.m3x.backdrop.effects

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toSize
import top.ltfan.m3x.backdrop.internal.BoundaryGeometry
import top.ltfan.m3x.backdrop.internal.blur
import top.ltfan.m3x.backdrop.internal.clipOutline

/** Coverage for freeform outlines uses the same native path rasterization as clipSurface. */
internal data class MipMatte(
    val geometry: BoundaryGeometry,
    val output: IntRect,
    val radius: Float?,
    val offset: Offset,
) {
    fun place(atlas: IntSize, previousBelow: Boolean? = null): IntRect {
        val w = output.width
        val h = output.height
        val below = maxOf(w, atlas.width).toLong() * (atlas.height + h)
        val beside = maxOf(h, atlas.height).toLong() * (atlas.width + w)
        // Keep the current orientation across near ties to avoid swapping the backing axes.
        val useBelow =
            when (previousBelow) {
                true -> below * 100 <= beside * 103
                false -> below * 103 < beside * 100
                null -> below <= beside
            }
        val origin = if (useBelow) IntOffset(0, atlas.height) else IntOffset(atlas.width, 0)
        return IntRect(origin, output.size)
    }

    fun draw(scope: DrawScope, tile: IntRect, outline: Outline) =
        with(scope) {
            clipRect(
                tile.left.toFloat(),
                tile.top.toFloat(),
                tile.right.toFloat(),
                tile.bottom.toFloat(),
            ) {
                translate((tile.left - output.left).toFloat(), (tile.top - output.top).toFloat()) {
                    // White shadow under black coverage stores shadow in RGB and their union in
                    // alpha.
                    if (radius != null) {
                        val paint =
                            Paint().apply {
                                color = Color.White
                                blur(radius)
                            }
                        translate(offset.x, offset.y) {
                            drawContext.canvas.drawOutline(outline, paint)
                        }
                    }
                    val canvas = drawContext.canvas
                    canvas.save()
                    canvas.clipOutline(outline, if (outline is Outline.Rounded) Path() else null)
                    drawRect(
                        Color.Black,
                        Offset(output.left.toFloat(), output.top.toFloat()),
                        output.size.toSize(),
                    )
                    canvas.restore()
                }
            }
        }
}
