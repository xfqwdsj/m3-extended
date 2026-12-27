package top.ltfan.m3x.backdrop

import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ObserverModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.invalidatePlacement
import androidx.compose.ui.node.observeReads
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.node.requireLayoutDirection
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.ceil
import kotlin.math.floor
import top.ltfan.m3x.backdrop.backdrops.LayerBackdrop
import top.ltfan.m3x.backdrop.highlight.HighlightRenderHost
import top.ltfan.m3x.backdrop.highlight.LocalHighlightPrecision
import top.ltfan.m3x.backdrop.highlight.LocalHighlightSdfSettings
import top.ltfan.m3x.backdrop.interaction.InteractionRegistry
import top.ltfan.m3x.backdrop.interaction.LocalInteractionRegistry
import top.ltfan.m3x.backdrop.internal.BackdropSourceRenderer
import top.ltfan.m3x.backdrop.internal.ShapeProvider
import top.ltfan.m3x.backdrop.internal.SurfaceBounds
import top.ltfan.m3x.backdrop.internal.SurfaceIsolationElement
import top.ltfan.m3x.backdrop.internal.clipOutline
import top.ltfan.m3x.backdrop.internal.recordLayer

/**
 * Draws an explicitly ordered background graph, then child content, then an optional foreground.
 * [backgroundAlpha] applies once to the whole background and leaves children and foreground alone.
 * At zero, background recording is skipped; an exported result is recorded transparent. Null
 * [render] and [insets] inherit producers at this modifier's use position. [exportedBackdrop]
 * receives the selected graph image as a finite source. Its visible bounds are rounded outward in
 * layer-storage coordinates to include every touched pixel.
 */
internal fun Modifier.backdropDeclaration(
    backdrop: Backdrop,
    shape: () -> Shape,
    backgroundAlpha: () -> Float = { 1f },
    insets: (() -> BackdropInsets)? = null,
    layerBlock: (GraphicsLayerScope.() -> Unit)? = null,
    exportedBackdrop: LayerBackdrop? = null,
    render: (BackdropRenderScope.() -> Unit)? = null,
): Modifier {
    val bounds = SurfaceBounds()
    return this.graphicsLayer {
            layerBlock?.invoke(this)
            alpha = if (alpha == 0f) 0f else 1f
            compositingStrategy = CompositingStrategy.Auto
            renderEffect = null
            colorFilter = null
            shadowElevation = 0f
            outsets = bounds.outsets(outsets, this)
        }
        .then(SurfaceIsolationElement(bounds, layerBlock))
        .then(
            RenderBackdropElement(
                backdrop,
                ShapeProvider(shape),
                render,
                backgroundAlpha,
                insets,
                layerBlock,
                exportedBackdrop,
                bounds,
            ),
        )
}

private data class RenderBackdropElement(
    val backdrop: Backdrop,
    val shape: ShapeProvider,
    val render: (BackdropRenderScope.() -> Unit)?,
    val alpha: () -> Float,
    val insets: (() -> BackdropInsets)?,
    val layerBlock: (GraphicsLayerScope.() -> Unit)?,
    val exported: LayerBackdrop?,
    val bounds: SurfaceBounds,
) : ModifierNodeElement<RenderBackdropNode>() {
    override fun create(): RenderBackdropNode = RenderBackdropNode(this)

    override fun update(node: RenderBackdropNode) {
        node.update(this)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "drawBackdrop"
        properties["render"] = render
        properties["backgroundAlpha"] = alpha
    }
}

internal expect fun CompositionLocalConsumerModifierNode.observeLayerLoss(
    onLoss: () -> Unit,
): (() -> Unit)?

private class RenderBackdropNode(var parameters: RenderBackdropElement) :
    DelegatingNode(),
    DrawModifierNode,
    LayoutModifierNode,
    GlobalPositionAwareModifierNode,
    ObserverModifierNode,
    CompositionLocalConsumerModifierNode {
    private val nodeReads = mutableMapOf<Int, GraphReads>()
    private val dirtyNodeIndices = mutableSetOf<Int>()
    private var dirtyAllNodes = true
    private val renderer =
        BackdropRenderer(
            { requireGraphicsContext() },
            NodeObserver(::observeNode),
            HighlightRenderHost(
                { coroutineScope },
                { currentValueOf(LocalHighlightSdfSettings) },
                { currentValueOf(LocalHighlightPrecision) },
            ),
        )
    private val sourceRenderer = BackdropSourceRenderer { requireGraphicsContext() }
    private var coordinates: LayoutCoordinates? = null
    private var renderScope: BackdropRenderScope? = null
    private var lightRegistry: InteractionRegistry? = null
    private var lightWindow: Any? = null
    private var lightsPresent: State<Boolean>? = null
    private var geometry: Geometry? = null
    private var declarationDirty = false
    private var resolutionDirty = false
    private var graphDirty = true
    private var graphFrame = 0L
    private var backgroundVisible = false
    private val resolutionReads = delegate(ResolutionReads())

    private inner class ResolutionReads : Modifier.Node(), ObserverModifierNode {
        override fun onObservedReadsChanged() {
            resolutionDirty = true
            this@RenderBackdropNode.invalidatePlacement()
            this@RenderBackdropNode.invalidateDraw()
        }

        fun observe(block: () -> Unit) {
            observeReads(block)
        }
    }

    private inner class GraphReads(private val index: Int) : Modifier.Node(), ObserverModifierNode {
        private var observing = false
        private var expectedNode: RenderImageNode? = null

        override fun onObservedReadsChanged() {
            val node = expectedNode ?: return
            if (!renderer.isReachableNode(index, node)) return
            dirtyNodeIndices += index
            graphDirty = true
            this@RenderBackdropNode.invalidateDraw()
        }

        fun observe(node: RenderImageNode, block: () -> Unit) {
            expectedNode = node
            observing = true
            observeReads(block)
        }

        fun clear() {
            if (!observing) return
            observeReads {}
            observing = false
            expectedNode = null
        }
    }

    private class PresentationLayer(val layer: GraphicsLayer, var recordedFrame: Long = -1L)

    private data class Geometry(
        val size: Size,
        val density: Float,
        val fontScale: Float,
        val direction: LayoutDirection,
    )

    private var epoch = -1
    private val contentPath = Path()
    private var outputs: Map<LayerBackdrop, BackdropImage> = emptyMap()
    private val presentationLayers = mutableMapOf<Int, PresentationLayer>()

    fun update(parameters: RenderBackdropElement) {
        if (this.parameters.exported !== parameters.exported)
            this.parameters.exported?.layerCoordinates = null
        this.parameters = parameters
        markAllNodesDirty()
        geometry?.let(::resolve)
        invalidateDraw()
    }

    private fun markAllNodesDirty() {
        dirtyAllNodes = true
        dirtyNodeIndices.clear()
        graphDirty = true
    }

    private fun observeNode(index: Int, block: () -> Unit) {
        val node = renderer.nodeAt(index)
        if (node == null) {
            block()
            return
        }
        val reads = nodeReads.getOrPut(index) { delegate(GraphReads(index)) }
        reads.observe(node, block)
    }

    private fun clearNodeObservations() {
        nodeReads.values.forEach(GraphReads::clear)
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        if (!isLookingAhead) {
            updateGeometry(
                Geometry(
                    Size(placeable.width.toFloat(), placeable.height.toFloat()),
                    density,
                    fontScale,
                    layoutDirection,
                ),
            )
        }
        return layout(placeable.width, placeable.height) {
            resolvePending()
            placeable.place(0, 0)
        }
    }

    private var stopObserving: (() -> Unit)? = null
    private var layersLost = false

    override fun onAttach() {
        stopObserving = observeLayerLoss {
            if (!layersLost) {
                layersLost = true
                invalidateDraw()
            }
        }
        epoch = currentValueOf(LocalBackdropRenderEpoch)
        markAllNodesDirty()
    }

    override fun onObservedReadsChanged() {
        declarationDirty = true
        markAllNodesDirty()
        invalidatePlacement()
        invalidateDraw()
    }

    private fun resolvePending() {
        val geometry = geometry ?: return
        if (declarationDirty || renderScope == null) resolve(geometry)
        else if (resolutionDirty) resolveImages(checkNotNull(renderScope))
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        this.coordinates = coordinates
        val density = requireDensity()
        val next =
            Geometry(
                Size(coordinates.size.width.toFloat(), coordinates.size.height.toFloat()),
                density.density,
                density.fontScale,
                requireLayoutDirection(),
            )
        val scope = renderScope
        if (
            geometry == next &&
                scope != null &&
                outputs.isEmpty() &&
                !renderer.usesPosition(scope.current.index) &&
                scope.foregroundImage?.let { renderer.usesPosition(it.index) } != true
        )
            return
        markAllNodesDirty()
        updateGeometry(next)
        outputs.keys.forEach { it.layerCoordinates = coordinates }
        invalidateDraw()
    }

    private fun updateGeometry(next: Geometry) {
        if (geometry == next && renderScope != null) {
            resolvePending()
            return
        }
        val previous = geometry
        val scope = renderScope
        geometry = next
        if (
            !declarationDirty &&
                scope != null &&
                !scope.readsSize &&
                previous?.copy(size = next.size) == next
        ) {
            scope.updateSize(next.size)
            resolveImages(scope)
        } else {
            resolve(next)
        }
    }

    private fun resolve(draw: Geometry) {
        declarationDirty = false
        renderScope = null
        markAllNodesDirty()
        clearNodeObservations()
        observeReads {
            val scope =
                BackdropRenderScope(
                    draw.density,
                    draw.fontScale,
                    draw.size,
                    parameters.shape.innerShape,
                    draw.direction,
                    resolveStyle = { currentValueOf(LocalBackdropStyle) },
                    interactionLightsPresent = ::hasInteractionLights,
                )
            val producer = parameters.render ?: currentValueOf(LocalBackdropRenderDefaults).render
            scope.producer()
            val next = scope.outputs.toMutableMap()
            parameters.exported?.let {
                require(it !in next) { "The modifier export already has a graph producer" }
                next[it] = scope.exportedImage ?: scope.current
            }
            require(next.keys.none { it === parameters.backdrop }) {
                "A graph cannot export to its source"
            }
            outputs.keys.forEach {
                if (it !in next) {
                    it.layerCoordinates = null
                    it.sourceBounds = null
                }
            }
            outputs = next
            next.keys.forEach { it.layerCoordinates = coordinates }
            scope.finishDeclaration()
            renderScope = scope
        }
        resolveImages(checkNotNull(renderScope))
    }

    private fun resolveImages(scope: BackdropRenderScope) {
        resolutionDirty = false
        graphDirty = true
        resolutionReads.observe {
            (val left, val top, val right, val bottom) =
                (parameters.insets
                    ?: scope.styleInsets
                    ?: currentValueOf(LocalBackdropRenderDefaults).insets)()
            val request =
                with(scope.density) {
                    Rect(
                        -left.toPx(),
                        -top.toPx(),
                        scope.size.width + right.toPx(),
                        scope.size.height + bottom.toPx(),
                    )
                }
            renderer.resolve(scope, request)
            dirtyAllNodes = false
            dirtyNodeIndices.clear()
            graphDirty = true
            val selected = outputs.values.mapTo(mutableSetOf(scope.current.index)) { it.index }
            presentationLayers.keys
                .toList()
                .filter { it !in selected }
                .forEach {
                    requireGraphicsContext()
                        .releaseGraphicsLayer(presentationLayers.remove(it)!!.layer)
                }
            parameters.bounds.effects = renderer.presentationExtension
        }
    }

    private fun hasInteractionLights(): Boolean {
        val registry = currentValueOf(LocalInteractionRegistry)
        val window = currentValueOf(LocalWindowInfo)
        if (lightsPresent == null || registry !== lightRegistry || window !== lightWindow) {
            lightRegistry = registry
            lightWindow = window
            lightsPresent =
                derivedStateOf(structuralEqualityPolicy()) {
                    registry?.lights?.any { it.window === window } == true
                }
        }
        return lightsPresent!!.value
    }

    override fun ContentDrawScope.draw() {
        val newEpoch = currentValueOf(LocalBackdropRenderEpoch)
        if (layersLost || epoch != newEpoch) {
            layersLost = false
            renderer.refresh()
            releasePresentationLayers()
            sourceRenderer.release()
            epoch = newEpoch
            graphDirty = true
        }
        val geometry = Geometry(size, density, fontScale, layoutDirection)
        if (this@RenderBackdropNode.geometry != geometry) {
            updateGeometry(geometry)
        }
        val alpha = parameters.alpha()
        requireAlpha(alpha)
        if (backgroundVisible != (alpha > 0f)) {
            backgroundVisible = alpha > 0f
            graphDirty = true
        }
        // Resolve on demand; producer observation covers updates while the graph is invisible.
        resolvePending()
        if (renderScope == null) resolve(geometry)
        val scope = renderScope!!
        val background = scope.current.index
        val foreground = scope.foregroundImage?.index
        val usesSource =
            renderer.usesSource(background) ||
                foreground?.let(renderer::usesSource) == true ||
                outputs.values.any { renderer.usesSource(it.index) }
        if (alpha == 1f) releasePresentationLayers()
        val window = currentValueOf(LocalWindowInfo)
        val entries =
            currentValueOf(LocalInteractionRegistry)
                ?.lights
                ?.filter { it.window === window }
                .orEmpty()
        val interaction = renderer.interactionFrame
        if (
            interaction.receiverWindow !== window ||
                interaction.receiverCoordinates !== coordinates ||
                interaction.interactionLights != entries
        ) {
            graphDirty = true
            renderer.invalidateGlassLighting()
        }
        interaction.publishInteraction(entries, window, coordinates)
        if (renderer.selectMipTarget(this, deferred = true)) {
            graphDirty = true
            dirtyAllNodes = true
        }
        if (
            renderer.bindSamplingSource {
                when (val backdrop = parameters.backdrop) {
                    is LayerBackdrop -> backdrop.samplingSource(coordinates, epoch)
                    is BelowBackdrop -> backdrop.samplingSource(coordinates, epoch)
                    else -> null
                }
            }
        )
            markAllNodesDirty()
        val recordGraph = graphDirty
        if (recordGraph) {
            graphDirty = false
            graphFrame++
            if (dirtyAllNodes) renderer.beginFrame() else renderer.beginFrame(dirtyNodeIndices)
            if (usesSource) sourceRenderer.beginFrame() else sourceRenderer.release()
        }
        try {
            val drawSource: DrawScope.(Rect) -> Unit = { request ->
                sourceRenderer.draw(this, scope.size, request, renderer.hasRasterMipConsumers) {
                    with(parameters.backdrop) {
                        drawBackdrop(scope.density, coordinates, parameters.layerBlock)
                    }
                }
            }
            fun DrawScope.prepareBackground(index: Int = background) {
                if (alpha == 0f) return
                if (alpha == 1f) return
                (val left, val top, val right, val bottom) = renderer.outputBounds(index)
                val origin = IntOffset(floor(left).toInt(), floor(top).toInt())
                val presentation =
                    presentationLayers.getOrPut(index) {
                        PresentationLayer(requireGraphicsContext().createGraphicsLayer())
                    }
                val layer = presentation.layer
                layer.topLeft = origin
                layer.alpha = alpha
                if (presentation.recordedFrame != graphFrame) {
                    layer.record(
                        Density(density, fontScale),
                        layoutDirection,
                        IntSize(
                            (ceil(right).toInt() - origin.x).coerceAtLeast(1),
                            (ceil(bottom).toInt() - origin.y).coerceAtLeast(1),
                        ),
                    ) {
                        drawContext.canvas.save()
                        drawContext.canvas.translate(-origin.x.toFloat(), -origin.y.toFloat())
                        renderer.draw(this, index, drawSource)
                        drawContext.canvas.restore()
                    }
                    presentation.recordedFrame = graphFrame
                }
            }

            fun DrawScope.drawBackground(index: Int = background) {
                if (alpha == 0f) return
                if (alpha == 1f) renderer.draw(this, index, drawSource)
                else drawLayer(presentationLayers.getValue(index).layer)
            }

            if (alpha > 0f) {
                if (alpha == 1f && outputs.isEmpty() && renderer.canDrawDirectly(background)) {
                    renderer.drawDirectly(this, background)
                } else {
                    // Prepare retained images before entering presentation or export recording.
                    if (recordGraph) renderer.prepare(this, background, drawSource)
                    prepareBackground()
                    drawBackground()
                }
            }
            val outline = parameters.shape.shape.createOutline(size, layoutDirection, this)
            val canvas = drawContext.canvas
            canvas.save()
            canvas.clipOutline(outline, contentPath)
            drawContent()
            canvas.restore()
            if (foreground != null) {
                if (outputs.isEmpty() && renderer.canDrawDirectly(foreground)) {
                    renderer.drawDirectly(this, foreground)
                } else {
                    if (recordGraph) renderer.prepare(this, foreground, drawSource)
                    renderer.draw(this, foreground, drawSource)
                }
            }
            for ([exported, image] in outputs) {
                val exportImage = image.index
                if (recordGraph && alpha > 0f) renderer.prepare(this, exportImage, drawSource)
                prepareBackground(exportImage)
                val visible = renderer.outputBounds(exportImage)
                // Consumers read only the selected output. The input halo belongs to the
                // producer and can be much larger than the presentation.
                val offset = Offset(-floor(visible.left), -floor(visible.top))
                exported.layerOffset = offset
                val width = ceil(visible.right + offset.x)
                val height = ceil(visible.bottom + offset.y)
                exported.sourceBounds =
                    if (visible.isEmpty) Rect.Zero else Rect(0f, 0f, width, height)
                recordLayer(
                    exported.recordingLayer,
                    IntSize(width.toInt().coerceAtLeast(1), height.toInt().coerceAtLeast(1)),
                ) {
                    drawContext.canvas.save()
                    drawContext.canvas.translate(offset.x, offset.y)
                    drawBackground(exportImage)
                    drawContext.canvas.restore()
                }
                exported.finishRecording()
            }
        } catch (failure: Throwable) {
            markAllNodesDirty()
            throw failure
        } finally {
            if (recordGraph && usesSource) sourceRenderer.endFrame()
            if (recordGraph && !graphDirty) {
                dirtyAllNodes = false
                dirtyNodeIndices.clear()
            }
        }
    }

    private fun releasePresentationLayers() {
        if (presentationLayers.isEmpty()) return
        val context = requireGraphicsContext()
        presentationLayers.values.forEach { context.releaseGraphicsLayer(it.layer) }
        presentationLayers.clear()
    }

    override fun onDetach() {
        stopObserving?.invoke()
        stopObserving = null
        releasePresentationLayers()
        renderer.close()
        sourceRenderer.release()
        outputs.keys.forEach {
            it.layerCoordinates = null
            it.sourceBounds = null
        }
        outputs = emptyMap()
        coordinates = null
        renderScope = null
        geometry = null
        lightsPresent = null
        lightRegistry = null
        lightWindow = null
    }
}
