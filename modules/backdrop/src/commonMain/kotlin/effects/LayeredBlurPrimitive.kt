package top.ltfan.m3x.backdrop.effects

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import kotlin.math.ceil
import kotlin.math.floor
import top.ltfan.m3x.backdrop.BackdropGeometry
import top.ltfan.m3x.backdrop.BackdropPrimitive
import top.ltfan.m3x.backdrop.BackdropPrimitiveContext
import top.ltfan.m3x.backdrop.BackdropPrimitiveDrawContext
import top.ltfan.m3x.backdrop.BackdropPrimitiveRenderer
import top.ltfan.m3x.backdrop.BackdropRamp
import top.ltfan.m3x.backdrop.BackdropRenderResources
import top.ltfan.m3x.backdrop.internal.pixelAligned
import top.ltfan.m3x.backdrop.recordLayerRegion

/** Retains gradient weights and branch layers independently of animated blur radii. */
internal data class LayeredBlurPrimitive(
    val radius: Float,
    val ramp: BackdropRamp,
    val levels: Int,
    val start: Offset,
    val end: Offset,
) : BackdropPrimitive<LayeredBlurPrimitive> {
    private val stops by lazy { layeredBlurStops(ramp, levels) }
    private val activeLevels: IntRange =
        floor(minOf(ramp.from, ramp.to) * (levels - 1)).toInt()..ceil(
                    maxOf(ramp.from, ramp.to) * (levels - 1),
                )
                .toInt()

    private data class Band(val level: Int, val output: Rect, val input: Rect)

    private var plannedOutput: Rect? = null
    private var plannedBands: List<Band> = emptyList()

    private fun plan(output: Rect): List<Band> {
        if (plannedOutput == output) return plannedBands
        val bands = buildList {
            for (level in activeLevels) {
                val band = layeredBlurBand(stops, level, levels, start, end, output) ?: continue
                val input =
                    if (level == 0) band
                    else band.pixelAligned().inflate(gaussianSupport(radiusAt(level)))
                add(Band(level, band, input))
            }
        }
        plannedOutput = output
        plannedBands = bands
        return bands
    }

    fun requiredInput(output: Rect): Rect {
        var left = output.left
        var top = output.top
        var right = output.right
        var bottom = output.bottom
        for (band in plan(output)) {
            left = minOf(left, band.input.left)
            top = minOf(top, band.input.top)
            right = maxOf(right, band.input.right)
            bottom = maxOf(bottom, band.input.bottom)
        }
        return Rect(left, top, right, bottom)
    }

    private fun radiusAt(level: Int): Float = radius * (level.toFloat() / (levels - 1))

    override fun bounds(geometry: BackdropGeometry): Rect = geometry.surfaceBounds

    override fun createRenderer(
        resources: BackdropRenderResources,
    ): BackdropPrimitiveRenderer<LayeredBlurPrimitive> = Renderer(resources)

    private class Branch(val weighted: GraphicsLayer, val blurred: GraphicsLayer?) {
        var brush: Brush? = null
        var radius = Float.NaN
        var outputBounds: Rect = Rect.Zero
        var blurredBounds: Rect = Rect.Zero
    }

    private class Renderer(resources: BackdropRenderResources) :
        BackdropPrimitiveRenderer<LayeredBlurPrimitive> {
        private var cached: LayeredBlurPrimitive? = null
        private var activeLevels = IntRange.EMPTY
        private val branches =
            resources.resourcePool<Int, Branch> { level ->
                val weighted =
                    createGraphicsLayer().apply {
                        compositingStrategy = CompositingStrategy.Offscreen
                        blendMode = BlendMode.Plus
                    }
                Branch(weighted, if (level == 0) null else createGraphicsLayer())
            }

        override fun prepare(primitive: LayeredBlurPrimitive, context: BackdropPrimitiveContext) {
            val old = cached
            if (
                old == null ||
                    old.ramp != primitive.ramp ||
                    old.levels != primitive.levels ||
                    old.start != primitive.start ||
                    old.end != primitive.end
            ) {
                val direction = layeredBlurStopDirection(primitive.stops)
                activeLevels = primitive.activeLevels
                branches.retainOnly(activeLevels.toSet())
                for (level in activeLevels) {
                    branches.getOrCreate(level).brush =
                        Brush.linearGradient(
                            *layeredBlurColors(primitive.stops, level, primitive.levels, direction)
                                .toTypedArray(),
                            start = primitive.start,
                            end = primitive.end,
                        )
                }
            }
            cached = primitive
            for (level in activeLevels) branches.getOrCreate(level).outputBounds = Rect.Zero
            for ((level, output, input) in primitive.plan(context.requestedBounds)) {
                val branch = branches.getOrCreate(level)
                val radius = primitive.radiusAt(level)
                if (branch.radius != radius) {
                    branch.blurred?.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
                    branch.radius = radius
                }
                branch.outputBounds = output
                branch.blurredBounds = input.intersect(context.inputBounds[0])
            }
        }

        override fun draw(
            scope: DrawScope,
            primitive: LayeredBlurPrimitive,
            context: BackdropPrimitiveDrawContext,
        ) {
            val extension = context.extension
            val input = context.input(0)
            for (level in activeLevels) {
                val branch = branches.getOrCreate(level)
                if (branch.outputBounds.isEmpty) continue
                branch.blurred?.let { layer ->
                    context.recordLayerRegion(layer, branch.blurredBounds) { input.draw(this) }
                }
                context.recordLayerRegion(branch.weighted, branch.outputBounds) {
                    val blurred = branch.blurred
                    if (blurred == null) input.draw(this) else drawLayer(blurred)
                    // Apply the weight after filtering, over the complete storage region.
                    drawRect(
                        checkNotNull(branch.brush),
                        Offset(-extension.left, -extension.top),
                        extension.expand(context.size),
                        blendMode = BlendMode.DstIn,
                    )
                }
                with(scope) { drawLayer(branch.weighted) }
            }
        }

        override fun refresh() {
            cached = null
        }
    }
}
