package top.ltfan.m3x.backdrop.highlight

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.ceil
import kotlin.math.floor
import top.ltfan.m3x.backdrop.BackdropImageInput
import top.ltfan.m3x.backdrop.BackdropRenderResources
import top.ltfan.m3x.backdrop.BuiltinShaderProgramCache
import top.ltfan.m3x.backdrop.RuntimeShader
import top.ltfan.m3x.backdrop.internal.createRuntimeShaderEffect
import top.ltfan.m3x.backdrop.internal.shaderUniformCapacity
import top.ltfan.m3x.compose.shape.toPath

internal class HighlightRoughSource(
    private val resources: BackdropRenderResources,
    private val programs: BuiltinShaderProgramCache<Int>,
) {
    private val mask =
        resources.createGraphicsLayer().apply {
            compositingStrategy = CompositingStrategy.Offscreen
            blendMode = BlendMode.DstIn
        }
    private val masked =
        resources.createGraphicsLayer().apply {
            compositingStrategy = CompositingStrategy.Offscreen
        }
    private val horizontal = resources.createGraphicsLayer()
    private val vertical = resources.createGraphicsLayer()
    private var maskOutline: Outline? = null
    private var maskBounds = Rect.Zero
    private var maskDensity: Density? = null
    private var maskDirection: LayoutDirection? = null
    private val shaderCache = LinkedHashMap<Int, Pair<RuntimeShader, RuntimeShader>>()
    private var capacity = 0
    private var horizontalShader: RuntimeShader? = null
    private var verticalShader: RuntimeShader? = null
    var bounds: Rect = Rect.Zero
        private set

    fun record(
        scope: DrawScope,
        input: BackdropImageInput,
        outline: Outline,
        required: Rect,
        radius: Float,
    ) {
        val left = floor(required.left)
        val top = floor(required.top)
        bounds = Rect(left, top, ceil(required.right), ceil(required.bottom))
        val size = IntSize(bounds.width.toInt(), bounds.height.toInt())
        val density = Density(scope.density, scope.fontScale)
        val direction = scope.layoutDirection
        if (
            maskOutline != outline ||
                maskBounds != bounds ||
                maskDensity != density ||
                maskDirection != direction
        ) {
            val path = outline.toPath()
            mask.record(density, direction, size) {
                translate(-left, -top) {
                    clipPath(path, ClipOp.Difference) {
                        drawRect(Color.White, bounds.topLeft, bounds.size)
                    }
                }
            }
            maskOutline = outline
            maskBounds = bounds
            maskDensity = density
            maskDirection = direction
        }
        masked.record(density, direction, size) {
            translate(-left, -top) { input.draw(this) }
            drawLayer(mask)
        }
        if (radius <= 0f) {
            horizontal.renderEffect = null
            vertical.renderEffect = null
            return
        }
        val nextCapacity = shaderUniformCapacity(ceil(radius).toInt(), minimum = 1)
        if (capacity != nextCapacity) {
            capacity = nextCapacity
            val shaders =
                shaderCache.remove(nextCapacity)
                    ?: programs
                        .obtain(nextCapacity) { roughSourceShader(nextCapacity) }
                        .let { program ->
                            program.create() to program.create()
                        }
            shaderCache[nextCapacity] = shaders
            while (shaderCache.size > 2) shaderCache.remove(shaderCache.keys.first())
            horizontalShader = shaders.first
            verticalShader = shaders.second
        }
        val layerBounds = Rect(Offset.Zero, bounds.size)
        val horizontalShader = checkNotNull(horizontalShader)
        val verticalShader = checkNotNull(verticalShader)
        horizontalShader.setFloatUniform("axis", 1f, 0f)
        verticalShader.setFloatUniform("axis", 0f, 1f)
        for (shader in listOf(horizontalShader, verticalShader)) {
            shader.bindHighlightColorSpace()
            shader.setFloatUniform("radius", radius)
            shader.setFloatUniform("sourceSize", bounds.width, bounds.height)
        }
        horizontal.renderEffect = createRuntimeShaderEffect(horizontalShader, "source", layerBounds)
        horizontal.record(density, direction, size) { drawLayer(masked) }
        vertical.renderEffect = createRuntimeShaderEffect(verticalShader, "source", layerBounds)
        vertical.record(density, direction, size) { drawLayer(horizontal) }
    }

    fun drawMasked(scope: DrawScope) {
        with(scope) { translate(bounds.left, bounds.top) { drawLayer(masked) } }
    }

    fun draw(scope: DrawScope) {
        with(scope) { translate(bounds.left, bounds.top) { drawLayer(vertical) } }
    }

    fun close() {
        for (layer in listOf(mask, masked, horizontal, vertical)) {
            layer.renderEffect = null
            resources.releaseGraphicsLayer(layer)
        }
    }
}
