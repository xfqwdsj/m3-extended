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
import top.ltfan.m3x.backdrop.BuiltinShaderProgramCache
import top.ltfan.m3x.backdrop.RuntimeShader
import top.ltfan.m3x.backdrop.internal.BoundaryGeometry
import top.ltfan.m3x.backdrop.internal.BoundaryShaderKind
import top.ltfan.m3x.backdrop.internal.bindBoundary
import top.ltfan.m3x.backdrop.internal.createRuntimeShaderEffect
import top.ltfan.m3x.backdrop.internal.shaderUniformCapacity

internal class HighlightBandSource(
    private val resources: BackdropRenderResources,
    private val programs: BuiltinShaderProgramCache<Signature>,
) {
    internal data class Signature(
        val kind: BoundaryShaderKind,
        val segments: Int,
        val group: Int,
        val samples: Int,
        val culls: Boolean,
    )

    private val layer = resources.createGraphicsLayer()
    private val shaderCache = LinkedHashMap<Signature, RuntimeShader>()
    private var signature: Signature? = null
    private var shader: RuntimeShader? = null
    private var bounds = Rect.Zero

    fun record(
        scope: DrawScope,
        input: BackdropImageInput,
        geometry: BoundaryGeometry,
        required: Rect,
        output: Rect,
        maximumSampleDistance: Float?,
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
        val culls = maximumSampleDistance != null
        val next =
            Signature(geometry.shaderKind(groupSize), segmentCapacity, groupSize, capacity, culls)
        if (signature != next) {
            val cached =
                shaderCache.remove(next)
                    ?: programs
                        .obtain(next) {
                            parallelLightBandSourceShader(
                                geometry,
                                segmentCapacity,
                                groupSize,
                                sampleCapacity = capacity,
                                cullEnabled = culls,
                            )
                        }
                        .create()
            shaderCache[next] = cached
            while (shaderCache.size > 2) shaderCache.remove(shaderCache.keys.first())
            shader = cached
            signature = next
        }
        val shader = checkNotNull(shader)
        geometry.bindBoundary(shader, segmentCapacity, groupSize)
        shader.bindHighlightColorSpace()
        shader.setFloatUniform("origin", -bounds.left, -bounds.top)
        shader.setFloatUniform("sourceOrigin", -bounds.left, -bounds.top)
        shader.setFloatUniform("bandRadius", distance)
        maximumSampleDistance?.let { shader.setFloatUniform("maximumSampleDistance", it) }
        val origin = Offset(-bounds.left, -bounds.top)
        (
            val sourceLeft = left,
            val sourceTop = top,
            val sourceRight = right,
            val sourceBottom = bottom) =
            input.bounds.translate(origin)
        (
            val outputLeft = left,
            val outputTop = top,
            val outputRight = right,
            val outputBottom = bottom) =
            output.translate(origin)
        shader.setFloatUniform(
            "outputBounds",
            outputLeft,
            outputTop,
            outputRight,
            outputBottom,
        )
        shader.setFloatUniform(
            "sourceBounds",
            sourceLeft,
            sourceTop,
            sourceRight,
            sourceBottom,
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
