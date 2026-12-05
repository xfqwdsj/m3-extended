package top.ltfan.m3x.backdrop.highlight

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import kotlin.math.ceil
import kotlin.math.floor
import top.ltfan.m3x.backdrop.BackdropImageInput
import top.ltfan.m3x.backdrop.BackdropRenderResources
import top.ltfan.m3x.backdrop.RuntimeShader
import top.ltfan.m3x.backdrop.internal.BoundaryGeometry
import top.ltfan.m3x.backdrop.internal.BoundaryShaderKind
import top.ltfan.m3x.backdrop.internal.bindBoundary
import top.ltfan.m3x.backdrop.internal.createRuntimeShaderEffect
import top.ltfan.m3x.backdrop.internal.shaderUniformCapacity

internal class HighlightBandSource(private val resources: BackdropRenderResources) {
    private data class Signature(
        val kind: BoundaryShaderKind,
        val segments: Int,
        val group: Int,
        val samples: Int,
    )

    private val layer = resources.createGraphicsLayer()
    private var signature: Signature? = null
    private var shader: RuntimeShader? = null
    private var bounds = Rect.Zero

    fun record(
        scope: DrawScope,
        input: BackdropImageInput,
        geometry: BoundaryGeometry,
        required: Rect,
        output: Rect,
        distance: Float,
        roughSource: HighlightRoughSource,
        roughness: Float,
    ) {
        bounds =
            Rect(
                floor(required.left),
                floor(required.top),
                ceil(required.right),
                ceil(required.bottom),
            )
        val width = bounds.width.toInt()
        val height = bounds.height.toInt()
        val capacity = shaderUniformCapacity(ceil(distance * 3f + 4f).toInt().coerceIn(1, 4096))
        val segmentCapacity = shaderUniformCapacity(maxOf(1, geometry.segmentCount))
        val groupSize = geometry.segmentGroupSize(segmentCapacity)
        val next = Signature(geometry.shaderKind(groupSize), segmentCapacity, groupSize, capacity)
        if (signature != next) {
            shader =
                RuntimeShader(
                    parallelLightBandSourceShader(
                        geometry,
                        segmentCapacity,
                        groupSize,
                        sampleCapacity = capacity,
                    ),
                )
            signature = next
        }
        val shader = checkNotNull(shader)
        geometry.bindBoundary(shader, segmentCapacity, groupSize)
        shader.bindHighlightColorSpace()
        shader.setFloatUniform("origin", -bounds.left, -bounds.top)
        shader.setFloatUniform("sourceOrigin", -bounds.left, -bounds.top)
        shader.setFloatUniform("bandRadius", distance)
        val origin = Offset(-bounds.left, -bounds.top)
        val sourceBounds = input.bounds.translate(origin)
        val outputBounds = output.translate(origin)
        shader.setFloatUniform(
            "outputBounds",
            outputBounds.left,
            outputBounds.top,
            outputBounds.right,
            outputBounds.bottom,
        )
        shader.setFloatUniform(
            "sourceBounds",
            sourceBounds.left,
            sourceBounds.top,
            sourceBounds.right,
            sourceBounds.bottom,
        )
        val size = IntSize(width, height)
        layer.renderEffect =
            createRuntimeShaderEffect(
                shader,
                "environment",
                Rect(Offset.Zero, Size(size.width.toFloat(), size.height.toFloat())),
            )
        layer.record(Density(scope.density, scope.fontScale), scope.layoutDirection, size) {
            translate(-bounds.left, -bounds.top) {
                if (roughness > 0f) roughSource.draw(this) else roughSource.drawMasked(this)
            }
        }
    }

    fun draw(scope: DrawScope) {
        with(scope) { translate(bounds.left, bounds.top) { drawLayer(layer) } }
    }

    fun close() {
        layer.renderEffect = null
        resources.releaseGraphicsLayer(layer)
    }
}
