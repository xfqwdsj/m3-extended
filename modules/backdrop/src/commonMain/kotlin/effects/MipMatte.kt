package top.ltfan.m3x.backdrop.effects

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toSize
import top.ltfan.m3x.backdrop.BackdropPrimitiveDrawContext
import top.ltfan.m3x.backdrop.RuntimeShader
import top.ltfan.m3x.backdrop.asComposeShader
import top.ltfan.m3x.backdrop.internal.BoundaryGeometry
import top.ltfan.m3x.backdrop.internal.MipReplay
import top.ltfan.m3x.backdrop.internal.blur
import top.ltfan.m3x.backdrop.internal.clipOutline

/** Coverage for freeform outlines uses the same native path rasterization as clipSurface. */
internal data class MipMatte(
    val geometry: BoundaryGeometry,
    val output: IntRect,
    val radius: Float?,
    val offset: Offset,
) {
    // Even quarter-resolution replay keeps at least four texels per sigma.
    val canReduceShadow: Boolean
        get() = radius != null && radius >= 16f && minOf(output.width, output.height) >= 512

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

    /** The consumer cuts the blurred mask with the same field at full resolution. */
    fun recordFieldShadow(
        context: BackdropPrimitiveDrawContext,
        layer: GraphicsLayer,
        field: RuntimeShader,
        mask: RuntimeShader,
    ) {
        val blur = checkNotNull(radius) * .5f
        mask.bindMipPathField("field", field)
        mask.setFloatUniform("shift", output.left - offset.x, output.top - offset.y)
        layer.renderEffect = BlurEffect(blur, blur, TileMode.Clamp)
        val size = IntSize((output.width + 1) / 2, (output.height + 1) / 2)
        layer.record(context.density, context.layoutDirection, size) {
            drawRect(ShaderBrush(mask.asComposeShader()))
        }
    }

    /** Keep the shadow out of transparent atlas texels, including at odd output sizes. */
    fun drawFieldShadow(scope: DrawScope, layer: GraphicsLayer, tile: IntRect, slot: IntRect?) =
        with(scope) {
            val origin = if (slot == null) tile.topLeft else IntOffset.Zero
            translate(origin.x.toFloat(), origin.y.toFloat()) {
                clipRect(0f, 0f, output.width.toFloat(), output.height.toFloat()) {
                    if (slot != null) {
                        drawContext.canvas.clipRect(
                            slot.left.toFloat(),
                            slot.top.toFloat(),
                            slot.right.toFloat(),
                            slot.bottom.toFloat(),
                            ClipOp.Difference,
                        )
                    }
                    scale(2f, Offset.Zero) { drawLayer(layer) }
                }
            }
        }

    fun draw(
        scope: DrawScope,
        tile: IntRect,
        outline: Outline,
        replay: MipReplay? = null,
    ) =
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
                        // Coverage drives refraction and the exterior stroke at full resolution.
                        if (replay != null && canReduceShadow) {
                            translate(output.left.toFloat(), output.top.toFloat()) {
                                replay.drawShadow(drawContext.canvas, output.size) { canvas ->
                                    canvas.translate(offset.x - output.left, offset.y - output.top)
                                    canvas.drawOutline(outline, paint)
                                }
                            }
                        } else {
                            translate(offset.x, offset.y) {
                                drawContext.canvas.drawOutline(outline, paint)
                            }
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
