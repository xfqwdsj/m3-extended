package top.ltfan.m3x.backdrop

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.fastForEach
import androidx.compose.ui.util.fastForEachIndexed
import androidx.compose.ui.util.packInts
import androidx.compose.ui.util.unpackInt1
import androidx.compose.ui.util.unpackInt2
import kotlin.math.ceil
import kotlin.math.floor
import top.ltfan.m3x.backdrop.RenderImageNode.Process as ProcessNode
import top.ltfan.m3x.backdrop.effects.BackdropMipPyramidPool
import top.ltfan.m3x.backdrop.effects.SamplingSource
import top.ltfan.m3x.backdrop.effects.SharedMipSourcePrimitive
import top.ltfan.m3x.backdrop.highlight.HighlightPrecision
import top.ltfan.m3x.backdrop.internal.BackdropPrimitiveRuntime
import top.ltfan.m3x.backdrop.internal.FailureCollector
import top.ltfan.m3x.backdrop.internal.SurfaceClipPath
import top.ltfan.m3x.backdrop.internal.clipOutline
import top.ltfan.m3x.backdrop.internal.clipToExtendedShape
import top.ltfan.m3x.backdrop.internal.extendedSurfaceClipBounds
import top.ltfan.m3x.backdrop.internal.hasFiniteEdges
import top.ltfan.m3x.backdrop.internal.hasFiniteSize
import top.ltfan.m3x.backdrop.internal.inverseSourceTransform
import top.ltfan.m3x.backdrop.internal.isOrdered
import top.ltfan.m3x.backdrop.internal.mipReplay
import top.ltfan.m3x.backdrop.internal.pixelAligned

/**
 * Evaluates image declarations through recorded layers and platform effects.
 *
 * The caller owns snapshot observation, frame invalidation and the graphics context. Use this
 * renderer on the context's drawing thread, and close it before replacing that context. Resolve a
 * declaration and call [beginFrame] before drawing. Begin another frame when source or drawing
 * inputs change. Shared images record at most once per frame. [close] releases native resources; a
 * later [resolve] can reuse the renderer. Modifier-based rendering supplies window coordinates and
 * interaction lighting and can retain unaffected recordings across frames.
 */
public class BackdropRenderer
internal constructor(
    private val context: () -> GraphicsContext,
    private val observeNode: NodeObserver,
    private val primitiveRuntime: BackdropPrimitiveRuntime? = null,
    private val highlightPrecision: HighlightPrecision = HighlightPrecision.Default,
) : AutoCloseable {
    public constructor(
        context: () -> GraphicsContext,
    ) : this(
        context,
        NodeObserver { _, block -> block() },
    )

    /**
     * Creates a renderer with explicit contour accuracy and pixel integration settings.
     *
     * @param highlightPrecision the precision for direct contour rendering. The SDF divisor applies
     *   to field preparation managed by Compose modifiers.
     * @param context provides the caller-owned graphics context.
     */
    public constructor(
        highlightPrecision: HighlightPrecision,
        context: () -> GraphicsContext,
    ) : this(context, NodeObserver { _, block -> block() }, highlightPrecision = highlightPrecision)

    private var resolved = false
    private var frameReady = false
    private val outlinePath = SurfaceClipPath()
    private val layers = mutableMapOf<Int, GraphicsLayer>()
    private val effectLayers = mutableMapOf<Int, MutableList<GraphicsLayer>>()
    private val primitives = mutableMapOf<Int, PrimitiveInstance>()
    private val primitiveNeedsPrepare = mutableSetOf<Int>()
    private val primitiveContexts = mutableMapOf<Int, PrimitiveContext>()
    private lateinit var primitiveGeometry: PrimitiveGeometry
    internal var interactionFrame = ProcessedBackdropFrame()
    private val mipPyramids = BackdropMipPyramidPool(context)

    private var sampledSource = -1
    private var bypassSourceRecording = false

    internal fun bindSamplingSource(resolve: () -> SamplingSource?): Boolean {
        val input = sampledSource
        val next = if (input < 0) null else resolve()
        if (!mipPyramids.bind(input, next)) return false
        dirtyNodes.fill(true)
        return true
    }

    internal val hasRasterMipConsumers: Boolean
        get() = mipPyramids.hasReservations && mipPyramids.replay == null

    internal fun selectMipTarget(target: DrawScope, deferred: Boolean): Boolean {
        if (!mipPyramids.hasReservations) return false
        val next = target.drawContext.canvas.mipReplay(deferred)
        if (mipPyramids.replay === next) return false
        mipPyramids.replay = next
        dirtyNodes.fill(true)
        return true
    }

    internal val mipPyramidBuildCount: Int
        get() = mipPyramids.buildCount

    internal val mipPyramidEntryCount: Int
        get() = mipPyramids.entryCount

    private class EffectScope : BackdropEffectScopeImpl() {
        var resolvedShape: Shape = RectangleShape
        override val shape: Shape
            get() = resolvedShape
    }

    private val effects = mutableMapOf<Int, EffectScope>()
    private var compositePaint: Paint? = null
    private var graph: List<RenderImageNode> = emptyList()
    private val domains = mutableListOf<Rect>()
    private var requests = arrayOfNulls<Rect>(0)
    private var outputKeys = arrayOfNulls<OutputKey>(0)
    private var outputVersions = LongArray(0)
    private var inputVersions = arrayOfNulls<LongArray>(0)
    private var dirtyNodes = BooleanArray(0)
    private var nextOutputVersion = 1L
    private var recordingCounts = LongArray(0)
    private var inverseTransforms = arrayOfNulls<Matrix>(0)
    private var aliases = IntArray(0)
    private var reachable = BooleanArray(0)
    private var storageOrigins = LongArray(0)
    private var storageSizes = LongArray(0)
    private var consumers = IntArray(0)
    private var filterInputs = IntArray(0)
    private var filterRequests = arrayOfNulls<Rect>(0)
    private var filterPlans = arrayOfNulls<BackdropFilterPlan>(0)
    private var imageInputs = BooleanArray(0)
    private var inlinedSources = BooleanArray(0)
    private var inlineDrawing = BooleanArray(0)
    private var directDrawing = BooleanArray(0)
    private var sourceInputs = BooleanArray(0)
    private var positionInputs = BooleanArray(0)
    private var fused = BooleanArray(0)
    private var resolvedScope: BackdropRenderScope? = null

    private data class GeometryKey(
        val size: Size,
        val shape: Shape,
        val density: Float,
        val fontScale: Float,
        val layoutDirection: LayoutDirection,
    )

    private data class OutputKey(
        val node: RenderImageNode,
        val request: Rect,
        val origin: Long,
        val size: Long,
        val geometry: GeometryKey,
        val effects: List<RenderEffect>,
    )

    private val scope: BackdropRenderScope
        get() = checkNotNull(resolvedScope) { "Resolve a declaration before accessing its images" }

    /** Sampling and decoration padding resolved around the declaration's measured surface. */
    public var extension: BackdropExtension = None
        private set

    /** Only presented pixels reach the layer enclosing child content. */
    internal var presentationExtension: BackdropExtension = None
        private set

    private var surfaceRegion: Rect = Zero
    internal var visible: Rect = Zero
        private set

    /**
     * Seals [scope] and resolves its outputs for finite, non-inverted surface-pixel [requested]
     * bounds. Call [beginFrame] after resolution. Re-resolve after geometry or effect inputs
     * change. Drawing inputs need only [beginFrame]. A failed resolution requires a successful
     * resolution before drawing again.
     */
    public fun resolve(scope: BackdropRenderScope, requested: Rect) {
        resolved = false
        frameReady = false
        require(
            requested.hasFiniteEdges && requested.hasFiniteSize && requested.isOrdered,
        ) {
            "Requested bounds must be finite and non-inverted"
        }
        scope.finishDeclaration()
        this.resolvedScope = scope
        graph = scope.graph
        if (outputKeys.size != graph.size) {
            outputKeys = outputKeys.copyOf(graph.size)
            outputVersions = outputVersions.copyOf(graph.size)
            inputVersions = inputVersions.copyOf(graph.size)
            dirtyNodes = dirtyNodes.copyOf(graph.size)
            recordingCounts = recordingCounts.copyOf(graph.size)
            inverseTransforms = inverseTransforms.copyOf(graph.size)
            reachable = BooleanArray(graph.size)
            aliases = IntArray(graph.size)
            storageOrigins = LongArray(graph.size)
            storageSizes = LongArray(graph.size)
            consumers = IntArray(graph.size)
            filterInputs = IntArray(graph.size)
            filterRequests = arrayOfNulls(graph.size)
            filterPlans = filterPlans.copyOf(graph.size)
            imageInputs = BooleanArray(graph.size)
            inlinedSources = BooleanArray(graph.size)
            fused = BooleanArray(graph.size)
            inlineDrawing = BooleanArray(graph.size)
            directDrawing = BooleanArray(graph.size)
            sourceInputs = BooleanArray(graph.size)
            positionInputs = BooleanArray(graph.size)
        }
        reachable.fill(false)
        fun visit(index: Int) {
            if (reachable[index]) return
            reachable[index] = true
            when (val node = graph[index]) {
                is RenderImageNode.Isolation -> visit(node.input)
                is RenderImageNode.DeferredPrimitive ->
                    node.possibleInputs.forEach { visit(it.index) }
                is RenderImageNode.DrawWithContent -> visit(node.input)
                is RenderImageNode.SurfaceClip -> visit(node.input)
                is RenderImageNode.ShapeClip -> visit(node.input)
                is RenderImageNode.Paint -> node.input?.let(::visit)
                is RenderImageNode.Process -> visit(node.input)
                is RenderImageNode.Composite -> {
                    visit(node.destination)
                    visit(node.source)
                }
                is RenderImageNode.Mask -> {
                    visit(node.input)
                    visit(node.mask)
                }
                is RenderImageNode.Clip -> visit(node.input)
                is RenderImageNode.Transform -> visit(node.input)
                is RenderImageNode.Primitive<*> -> node.inputs.forEach { visit(it.image.index) }
                else -> Unit
            }
        }
        visit(scope.current.index)
        scope.foregroundImage?.let { visit(it.index) }
        scope.exportedImage?.let { visit(it.index) }
        scope.outputs.values.forEach { visit(it.index) }
        val effectIterator = effects.iterator()
        while (effectIterator.hasNext()) {
            val entry = effectIterator.next()
            val index = entry.key
            if (
                index in graph.indices &&
                    reachable[index] &&
                    graph[index] is RenderImageNode.Process
            )
                continue
            val effect = entry.value
            effectIterator.remove()
            effect.reset()
        }
        var coverage = requested
        for ([index, node] in graph.withIndex()) {
            if (reachable[index] && node is RenderImageNode.Process) {
                val effectScope = effects.getOrPut(index) { EffectScope() }
                effectScope.resolvedShape = scope.shape
                effectScope.size = scope.size
                effectScope.density = scope.density.density
                effectScope.fontScale = scope.density.fontScale
                effectScope.layoutDirection = scope.layoutDirection
                effectScope.prepareEffects(node.effects)
                effects[index] = effectScope
                with(scope.density) {
                    coverage =
                        union(
                            coverage,
                            Rect(
                                requested.left - effectScope.cover.left.toPx(),
                                requested.top - effectScope.cover.top.toPx(),
                                requested.right + effectScope.cover.right.toPx(),
                                requested.bottom + effectScope.cover.bottom.toPx(),
                            ),
                        )
                }
            }
        }
        surfaceRegion = coverage
        val clipBounds =
            if (graph.indices.any { reachable[it] && graph[it] is SurfaceClip })
                extendedSurfaceClipBounds(
                        scope.shape,
                        scope.size,
                        BackdropExtension(
                            -coverage.left,
                            -coverage.top,
                            coverage.right - scope.size.width,
                            coverage.bottom - scope.size.height,
                        ),
                        scope.density,
                        scope.layoutDirection,
                    )
                    .also(::validate)
            else Zero
        primitiveGeometry =
            PrimitiveGeometry(
                scope.density,
                scope.size,
                scope.shape,
                scope.layoutDirection,
                coverage,
            )
        var resolvedGraph: MutableList<RenderImageNode>? = null
        for (index in graph.indices) {
            val node = graph[index]
            if (reachable[index] && node is DeferredPrimitive) {
                val nodes = resolvedGraph ?: graph.toMutableList().also { resolvedGraph = it }
                nodes[index] = node.resolve(primitiveGeometry)
            }
        }
        graph = resolvedGraph ?: graph
        // Primitive output bounds describe visible pixels independently of their input footprints.
        domains.clear()
        for ([index, node] in graph.withIndex()) {
            if (!reachable[index] || node !is Transform) inverseTransforms[index] = null
            domains +=
                if (!reachable[index]) coverage
                else
                    when (node) {
                        RenderImageNode.Empty -> Zero
                        is RenderImageNode.Primitive<*> -> {
                            val output = node.primitive.bounds(primitiveGeometry).also(::validate)
                            if (node.includesFirstInputBounds) {
                                union(output, domains[node.inputs.first().image.index])
                            } else output
                        }
                        is RenderImageNode.Composite ->
                            union(domains[node.destination], domains[node.source])
                        is RenderImageNode.Paint ->
                            node.input?.let { union(domains[it], coverage) } ?: coverage
                        is RenderImageNode.Process -> union(domains[node.input], coverage)
                        is RenderImageNode.Isolation -> domains[node.input]
                        is RenderImageNode.Mask -> domains[node.input]
                        is RenderImageNode.Clip -> domains[node.input]
                        is RenderImageNode.Transform -> {
                            val inverse =
                                inverseTransforms[index]
                                    ?: Matrix().also { inverseTransforms[index] = it }
                            inverseSourceTransform(node.matrix, inverse)
                            node.matrix.map(domains[node.input])
                        }
                        else -> coverage
                    }
        }
        visible = domains[scope.current.index]
        validate(visible)
        val presented = scope.foregroundImage?.let { union(visible, domains[it.index]) } ?: visible
        presentationExtension = extensionFor(presented)
        if (requests.size == graph.size) requests.fill(null)
        else requests = arrayOfNulls(graph.size)
        request(scope.current.index, visible)
        scope.foregroundImage?.let { request(it.index, domains[it.index]) }
        scope.exportedImage?.let { request(it.index, domains[it.index]) }
        scope.outputs.values.forEach { request(it.index, domains[it.index]) }
        val primitiveSampling = mutableMapOf<Int, List<Rect>>()
        var bounds = visible
        for (index in graph.indices.reversed()) {
            val output = requests[index] ?: continue
            bounds = union(bounds, output)
            when (val node = graph[index]) {
                is RenderImageNode.Process -> {
                    val effectScope = effects.getValue(index)
                    effectScope.measureStages(output, scope.size.width, scope.size.height)
                    request(node.input, effectScope.samplingBounds.pixelAligned())
                    bounds =
                        union(
                            bounds,
                            Rect(
                                -effectScope.extension.left,
                                -effectScope.extension.top,
                                scope.size.width + effectScope.extension.right,
                                scope.size.height + effectScope.extension.bottom,
                            ),
                        )
                }
                is RenderImageNode.Isolation -> request(node.input, output)
                is RenderImageNode.DrawWithContent ->
                    request(node.input, node.sampling.requiredInput(output))
                is RenderImageNode.SurfaceClip ->
                    request(node.input, intersection(output, clipBounds))
                is RenderImageNode.ShapeClip -> request(node.input, output)
                is RenderImageNode.Paint -> node.input?.let { request(it, output) }
                is RenderImageNode.Composite -> {
                    request(node.destination, output)
                    request(node.source, output)
                }
                is RenderImageNode.Mask -> {
                    request(node.input, output)
                    request(node.mask, output)
                }
                is RenderImageNode.Clip -> request(node.input, output)
                is RenderImageNode.Transform -> {
                    val inverse = checkNotNull(inverseTransforms[index])
                    val mapped = inverse.map(output)
                    val integerTranslation =
                        inverse[0, 0] == 1f &&
                            inverse[1, 1] == 1f &&
                            inverse[0, 1] == 0f &&
                            inverse[1, 0] == 0f &&
                            floor(inverse[3, 0]) == inverse[3, 0] &&
                            floor(inverse[3, 1]) == inverse[3, 1]
                    request(node.input, if (integerTranslation) mapped else mapped.inflate(1f))
                }
                is RenderImageNode.Primitive<*> -> {
                    val region = intersection(output, domains[index])
                    if (!region.isEmpty) {
                        val required =
                            node.inputs.map { it.sampling.requiredInput(region).also(::validate) }
                        primitiveSampling[index] = required
                        node.inputs.forEachIndexed { i, input ->
                            request(input.image.index, required[i])
                        }
                    }
                }
                else -> Unit
            }
        }
        extension = extensionFor(bounds)
        for ([index, effect] in effects) {
            if (requests[index] != null) effect.buildEffects(extension) else effect.passes.clear()
        }
        for (index in graph.indices) {
            val requestedOutput = requests[index] ?: continue
            val node = graph[index]
            (
                val outputLeft = left,
                val outputTop = top,
                val outputRight = right,
                val outputBottom = bottom) =
                if (node is SurfaceClip) intersection(requestedOutput, clipBounds)
                else requestedOutput
            val filtered = node is RenderImageNode.Process
            // Native effects retain the shared filter coordinate space. Other nodes only store
            // their requested pixels, with integer origins preserving surface-local sampling.
            val left = if (filtered) -extension.left else floor(outputLeft)
            val top = if (filtered) -extension.top else floor(outputTop)
            val right = if (filtered) scope.size.width + extension.right else ceil(outputRight)
            val bottom = if (filtered) scope.size.height + extension.bottom else ceil(outputBottom)
            storageOrigins[index] = packInts(left.toInt(), top.toInt())
            storageSizes[index] = packInts(ceil(right - left).toInt(), ceil(bottom - top).toInt())
        }
        val expressions = mutableMapOf<Pair<RenderImageNode, Rect>, Int>()
        // Identity stages and SrcOver draws with alpha 1 over transparent bases share input
        // storage.
        for (index in graph.indices) {
            aliases[index] = index
            if (requests[index] == null) continue
            val input =
                when (val node = graph[index]) {
                    is RenderImageNode.Process ->
                        if (effects.getValue(index).passes.isEmpty()) node.input else index
                    is Composite ->
                        if (
                            graph[node.destination] == Empty &&
                                node.alpha == 1f &&
                                node.blendMode == SrcOver
                        )
                            node.source
                        else index
                    else -> index
                }
            // Canonicalize pure operations after measuring their footprints. Drawing callbacks,
            // explicit isolations and mutable paths keep independent observation and storage.
            val canonical =
                when (val operation = graph[index]) {
                    is SurfaceClip -> operation.copy(input = aliases[operation.input])
                    is ShapeClip -> operation.copy(input = aliases[operation.input])
                    is Mask ->
                        operation.copy(
                            input = aliases[operation.input],
                            mask = aliases[operation.mask],
                        )
                    is Composite ->
                        operation.copy(
                            destination = aliases[operation.destination],
                            source = aliases[operation.source],
                        )
                    else -> null
                }
            aliases[index] =
                if (canonical != null && input == index) {
                    expressions.getOrPut(canonical to checkNotNull(requests[index])) { index }
                } else aliases[input]
        }
        resolveFilterRecordings()
        resolveDrawing()
        markIncompatibleOutputs()
        val sharedMipInputBounds = mutableMapOf<Int, Rect>()
        for ([index, required] in primitiveSampling) {
            (val primitive, val inputs) = graph[index] as RenderImageNode.Primitive<*>
            if (primitive !is SharedMipSourcePrimitive) continue
            inputs.forEachIndexed { input, value ->
                val key = aliases[value.image.index]
                val bounds = required[input]
                sharedMipInputBounds[key] =
                    sharedMipInputBounds[key]?.let { union(it, bounds) } ?: bounds
            }
        }
        // A source can bypass its padded recording only if every reader knows how to
        // sample the retained layer. Presentation, export and ordinary effects count too.
        val direct = sharedMipInputBounds.keys.singleOrNull { graph[it] === Source }
        var compatible = 0
        val candidate =
            direct?.takeIf { id ->
                for (index in graph.indices) {
                    if (requests[index] == null || aliases[index] != index) continue
                    (val primitive, val inputs) = graph[index] as? Primitive<*> ?: continue
                    val mip = primitive as? SharedMipSourcePrimitive ?: continue
                    if (aliases[inputs.single().image.index] != id) continue
                    if (!mip.acceptsLayer) return@takeIf false
                    compatible++
                }
                compatible > 0
            } ?: -1
        val bypass = candidate >= 0 && compatible == consumers[candidate]
        if (sampledSource != candidate || bypassSourceRecording != bypass) dirtyNodes.fill(true)
        sampledSource = candidate
        bypassSourceRecording = bypass
        val layerIterator = layers.iterator()
        while (layerIterator.hasNext()) {
            val entry = layerIterator.next()
            val index = entry.key
            if (
                index in graph.indices &&
                    requests[index] != null &&
                    aliases[index] == index &&
                    !fused[index] &&
                    !inlineDrawing[index]
            )
                continue
            val layer = entry.value
            layerIterator.remove()
            context().releaseGraphicsLayer(layer)
        }
        val effectLayerIterator = effectLayers.iterator()
        while (effectLayerIterator.hasNext()) {
            val [index, owned] = effectLayerIterator.next()
            val count =
                if (index in graph.indices && requests[index] != null && !fused[index])
                    (filterPlans[index]?.passes?.size ?: 1) - 1
                else 0
            while (owned.size > count) context()
                .releaseGraphicsLayer(owned.removeAt(owned.lastIndex))
            if (owned.isEmpty()) effectLayerIterator.remove()
        }
        primitiveContexts.clear()
        val primitiveIterator = primitives.iterator()
        while (primitiveIterator.hasNext()) {
            val entry = primitiveIterator.next()
            val index = entry.key
            if (
                index in graph.indices &&
                    requests[index] != null &&
                    graph[index] is Primitive<*> &&
                    !intersection(requests[index]!!, domains[index]).isEmpty
            )
                continue
            val primitive = entry.value
            primitiveIterator.remove()
            primitive.close()
        }
        mipPyramids.beginResolve()
        try {
            for (index in graph.indices) {
                if (requests[index] == null) continue
                val node = graph[index] as? Primitive<*> ?: continue
                val requestedOutput = intersection(requests[index]!!, domains[index])
                if (requestedOutput.isEmpty) continue
                val inputBounds =
                    if (node.primitive is SharedMipSourcePrimitive)
                        node.inputs.map { sharedMipInputBounds.getValue(aliases[it.image.index]) }
                    else primitiveSampling.getValue(index)
                val inputIdentities = node.inputs.map { aliases[it.image.index] }
                val primitiveContext =
                    PrimitiveContext(
                        primitiveGeometry,
                        extension,
                        domains[index],
                        requestedOutput,
                        inputBounds,
                        inputIdentities,
                        images = { input, generation ->
                            val id = node.inputs[input].image.index
                            PrimitiveImage(
                                inputBounds[input],
                                primitiveContexts.getValue(index),
                                generation,
                                inputIdentities[input],
                                outputVersions[aliases[id]],
                            ) {
                                layers.getValue(aliases[id])
                            }
                        },
                        interactionFrame,
                    )
                primitiveContexts[index] = primitiveContext
                preparePrimitive(index, node, primitiveContext)
            }
        } finally {
            mipPyramids.endResolve()
        }
        resolved = true
    }

    private fun extensionFor(bounds: Rect) =
        BackdropExtension(
            ceil(maxOf(0f, -bounds.left)),
            ceil(maxOf(0f, -bounds.top)),
            ceil(maxOf(0f, bounds.right - scope.size.width)),
            ceil(maxOf(0f, bounds.bottom - scope.size.height)),
        )

    private fun resolveFilterRecordings() {
        consumers.fill(0)
        fused.fill(false)
        inlinedSources.fill(false)
        for (index in filterPlans.indices) {
            if (
                requests[index] == null ||
                    aliases[index] != index ||
                    graph[index] !is RenderImageNode.Process
            )
                filterPlans[index] = null
        }
        filterRequests.fill(null)
        fun use(index: Int) {
            consumers[aliases[index]]++
        }
        // Output selections are readers too: a filter observed by foreground or export must
        // retain a separately drawable image even when its graph edge has one consumer.
        use(scope.current.index)
        scope.foregroundImage?.let { use(it.index) }
        scope.exportedImage?.let { use(it.index) }
        scope.outputs.values.forEach { use(it.index) }
        for (index in graph.indices) {
            if (requests[index] == null || aliases[index] != index) continue
            when (val node = graph[index]) {
                is RenderImageNode.Isolation -> use(node.input)
                is RenderImageNode.DrawWithContent -> use(node.input)
                is RenderImageNode.SurfaceClip -> use(node.input)
                is RenderImageNode.ShapeClip -> use(node.input)
                is RenderImageNode.Paint -> node.input?.let(::use)
                is RenderImageNode.Process -> use(node.input)
                is RenderImageNode.Composite -> {
                    use(node.destination)
                    use(node.source)
                }
                is RenderImageNode.Mask -> {
                    use(node.input)
                    use(node.mask)
                }
                is RenderImageNode.Clip -> use(node.input)
                is RenderImageNode.Transform -> use(node.input)
                is RenderImageNode.Primitive<*> -> node.inputs.forEach { use(it.image.index) }
                else -> Unit
            }
        }
        for (index in graph.indices) {
            if (requests[index] == null || aliases[index] != index) continue
            val node = graph[index] as? RenderImageNode.Process ?: continue
            val own = effects.getValue(index)
            val input = aliases[node.input]
            filterInputs[index] = input
            filterRequests[index] = own.samplingBounds.pixelAligned()
            val previous = filterPlans[input]?.takeIf { consumers[input] == 1 }
            val plan = filterPlans[index] ?: BackdropFilterPlan().also { filterPlans[index] = it }
            plan.update(previous, own)
            if (previous != null) {
                filterInputs[index] = filterInputs[input]
                filterRequests[index] = filterRequests[input]
                fused[input] = true
            }
            val source = filterInputs[index]
            if (graph[source] === Source && consumers[source] == 1) {
                inlinedSources[index] = true
                fused[source] = true
            }
        }
    }

    private fun resolveDrawing() {
        inlineDrawing.fill(false)
        directDrawing.fill(false)
        sourceInputs.fill(false)
        positionInputs.fill(false)
        imageInputs.fill(false)
        fun retain(index: Int) {
            imageInputs[aliases[index]] = true
        }
        retain(scope.current.index)
        scope.foregroundImage?.let { retain(it.index) }
        scope.exportedImage?.let { retain(it.index) }
        scope.outputs.values.forEach { retain(it.index) }
        for (index in graph.indices) {
            if (requests[index] == null) continue
            when (val node = graph[index]) {
                is Primitive<*> -> node.inputs.forEach { retain(it.image.index) }
                is DrawWithContent -> retain(node.input)
                is Mask -> retain(node.mask)
                else -> Unit
            }
        }
        for (index in graph.indices) {
            if (requests[index] == null || aliases[index] != index) continue
            val node = graph[index]
            val canInline =
                consumers[index] == 1 &&
                    !fused[index] &&
                    when (node) {
                        Empty,
                        Source,
                        is SurfaceClip,
                        is ShapeClip,
                        is Clip,
                        is Transform -> true
                        is RenderImageNode.Paint -> node.compositingStrategy == Auto
                        is Primitive<*> -> node.primitive.compositingStrategy == Auto
                        is Composite -> node.alpha == 1f && node.blendMode == SrcOver
                        else -> false
                    }
            inlineDrawing[index] = canInline && !imageInputs[index]
            var usesSource = node === Source
            // Primitives and drawWithContent callbacks can depend on placement.
            var usesPosition = usesSource || node is Primitive<*> || node is DrawWithContent
            // The direct path folds local paint and geometry into the enclosing recording.
            var drawsDirectly = canInline && node !== Source && node !is Primitive<*>
            forEachInput(index) { input ->
                val selected = aliases[input]
                usesSource = usesSource || sourceInputs[selected]
                usesPosition = usesPosition || positionInputs[selected]
                drawsDirectly = drawsDirectly && inlineDrawing[selected] && directDrawing[selected]
            }
            sourceInputs[index] = usesSource
            positionInputs[index] = usesPosition
            directDrawing[index] = drawsDirectly
        }
        fuseIsolatedDestinations()
    }

    // Walk backwards from a fresh transparent recording. Only its first destination sees the
    // same initial pixels as an independent layer. Following source draws keep their own blends.
    private fun fuseIsolatedDestinations() {
        for (index in graph.indices.reversed()) {
            if (requests[index] == null || aliases[index] != index || inlineDrawing[index]) continue
            val root = graph[index]
            val isolated =
                when (root) {
                    is Isolation,
                    is Mask -> true
                    is RenderImageNode.Paint -> root.compositingStrategy == Offscreen
                    is Composite -> root.blendMode != SrcOver
                    else -> false
                }
            if (!isolated) continue
            var node = root
            while (true) {
                val edge =
                    when (node) {
                        is Isolation -> node.input
                        is Mask -> node.input
                        is RenderImageNode.Paint -> node.input ?: break
                        is Composite -> node.destination
                        else -> break
                    }
                val input = aliases[edge]
                if (
                    consumers[input] != 1 ||
                        imageInputs[input] ||
                        requests[input] != requests[index]
                )
                    break
                node = graph[input]
                when (node) {
                    is RenderImageNode.Paint ->
                        if (
                            node.compositingStrategy != Auto &&
                                node.compositingStrategy != Offscreen
                        )
                            break
                    is Composite,
                    is Mask -> Unit
                    else -> break
                }
                inlineDrawing[input] = true
            }
        }
    }

    private fun markIncompatibleOutputs() {
        val geometry = geometryKey()
        for (index in graph.indices) {
            val request = requests[index] ?: continue
            val key = outputKey(index, request, geometry)
            if (outputVersions[index] == 0L || outputKeys[index] != key) {
                dirtyNodes[index] = true
            }
        }
    }

    private fun geometryKey(): GeometryKey =
        GeometryKey(
            scope.size,
            scope.shape,
            scope.density.density,
            scope.density.fontScale,
            scope.layoutDirection,
        )

    private fun effectiveRequest(index: Int): Rect =
        if (graph[index] is RenderImageNode.Process) checkNotNull(filterRequests[index])
        else checkNotNull(requests[index])

    private fun outputKey(index: Int, request: Rect, geometry: GeometryKey): OutputKey =
        OutputKey(
            node = graph[index],
            request = request,
            origin = storageOrigins[index],
            size = storageSizes[index],
            geometry = geometry,
            effects = filterPlans[index]?.passes?.map { it.effect }.orEmpty(),
        )

    private inline fun forEachInput(index: Int, use: (Int) -> Unit) {
        when (val node = graph[index]) {
            is Isolation -> use(node.input)
            is DrawWithContent -> use(node.input)
            is SurfaceClip -> use(node.input)
            is ShapeClip -> use(node.input)
            is RenderImageNode.Paint -> node.input?.let(use)
            is ProcessNode -> use(filterInputs[index])
            is Composite -> {
                use(node.destination)
                use(node.source)
            }
            is Mask -> {
                use(node.input)
                use(node.mask)
            }
            is Clip -> use(node.input)
            is Transform -> use(node.input)
            is Primitive<*> -> node.inputs.forEach { use(it.image.index) }
            else -> Unit
        }
    }

    private fun collectInputVersions(index: Int, versions: MutableList<Long>) {
        forEachInput(index) { input ->
            val selected = aliases[input]
            if (inlineDrawing[selected]) collectInputVersions(selected, versions)
            else versions.add(outputVersions[selected])
        }
    }

    private fun inputSnapshot(index: Int): LongArray =
        mutableListOf<Long>().also { collectInputVersions(index, it) }.toLongArray()

    private fun inputsMatch(index: Int): Boolean {
        val previous = inputVersions[index] ?: return false
        return previous.contentEquals(inputSnapshot(index))
    }

    private fun currentOutputKey(index: Int): OutputKey =
        outputKey(index, effectiveRequest(index), geometryKey())

    internal fun isReachableNode(index: Int, node: RenderImageNode): Boolean =
        resolved && index in graph.indices && requests[index] != null && graph[index] === node

    internal fun nodeAt(index: Int): RenderImageNode? =
        if (index in graph.indices) graph[index] else null

    internal fun recordingCount(index: Int): Long =
        if (index in recordingCounts.indices) recordingCounts[index] else 0L

    private fun preparePrimitive(
        index: Int,
        node: RenderImageNode.Primitive<*>,
        context: PrimitiveContext,
    ) {
        var instance = primitives[index]
        if (instance != null && !instance.matches(node)) {
            primitives.remove(index)
            instance.close()
            instance = null
        }
        val selected =
            instance
                ?: node
                    .createInstance(
                        graphics = this.context,
                        primitiveRuntime = primitiveRuntime,
                        highlightPrecision = highlightPrecision,
                        mipPyramids = mipPyramids,
                    )
                    .also { primitives[index] = it }
        try {
            selected.prepare(node, context)
            primitiveNeedsPrepare.remove(index)
        } catch (failure: Throwable) {
            primitives.remove(index)
            try {
                selected.close()
            } catch (cleanup: Throwable) {
                failure.addSuppressed(cleanup)
            }
            throw failure
        }
    }

    /** Visible surface-pixel bounds of [image], or the declaration's background when omitted. */
    public fun outputBounds(image: BackdropImage? = null): Rect = domains[imageIndex(image)]

    internal fun outputBounds(index: Int): Rect = domains[index]

    internal fun usesSource(index: Int): Boolean = sourceInputs[aliases[index]]

    internal fun usesPosition(index: Int): Boolean = positionInputs[aliases[index]]

    internal fun canDrawDirectly(index: Int): Boolean = directDrawing[aliases[index]]

    private fun imageIndex(image: BackdropImage?): Int {
        check(resolved) { "Resolve a declaration before accessing its images" }
        val selected = image ?: scope.current
        scope.validateImage(selected)
        require(requests[selected.index] != null) {
            "Image must be reachable from a selected output"
        }
        return selected.index
    }

    /**
     * Records a selected background, foreground or exported [image] and its dependencies. Recording
     * occurs in surface coordinates without presenting the result on [target].
     */
    public fun prepare(
        target: DrawScope,
        image: BackdropImage? = null,
        source: DrawScope.(Rect) -> Unit,
    ) {
        val index = imageIndex(image)
        requireOutput(index)
        check(frameReady) { "Begin a frame after resolving or refreshing the declaration" }
        requireTarget(target)
        selectMipTarget(target, deferred = false)
        if (domains[index].isEmpty || checkNotNull(requests[index]).isEmpty) return
        prepare(target, index, source)
    }

    /**
     * Presents a selected background, foreground or exported [image] in surface coordinates.
     * [source] draws requested source pixels in the same coordinates; it receives the full sampling
     * footprint and may be invoked for shared inputs. Target density and layout direction must
     * match the declaration's geometry.
     */
    public fun draw(
        target: DrawScope,
        image: BackdropImage? = null,
        source: DrawScope.(Rect) -> Unit,
    ) {
        val index = imageIndex(image)
        requireOutput(index)
        check(frameReady) { "Begin a frame after resolving or refreshing the declaration" }
        requireTarget(target)
        selectMipTarget(target, deferred = false)
        if (domains[index].isEmpty || checkNotNull(requests[index]).isEmpty) return
        draw(target, index, source)
    }

    private fun requireOutput(index: Int) {
        require(
            index == scope.current.index ||
                index == scope.foregroundImage?.index ||
                index == scope.exportedImage?.index ||
                scope.outputs.values.any { it.index == index },
        ) {
            "Select the image as the background, foreground or export before resolving"
        }
    }

    private fun requireTarget(target: DrawScope) {
        require(
            target.density == scope.density.density &&
                target.fontScale == scope.density.fontScale &&
                target.layoutDirection == scope.layoutDirection,
        ) {
            "Drawing density and layout direction must match the resolved declaration"
        }
    }

    /** Invalidates recorded images while retaining geometry, effects and reusable resources. */
    public fun beginFrame() {
        check(resolved) { "Resolve a declaration before beginning a frame" }
        dirtyNodes.fill(true)
        recordingCounts.fill(0L)
        frameReady = true
    }

    internal fun invalidateGlassLighting() {
        graph.forEachIndexed { index, node ->
            val effect = (node as? RenderImageNode.Primitive<*>)?.primitive
            if ((effect as? SharedMipSourcePrimitive)?.usesInteractionLights == true)
                dirtyNodes[index] = true
        }
    }

    internal fun beginFrame(indices: Set<Int>) {
        check(resolved) { "Resolve a declaration before beginning a frame" }
        for (index in indices) {
            if (index in graph.indices) dirtyNodes[index] = true
        }
        frameReady = true
    }

    internal fun prepare(
        target: DrawScope,
        index: Int,
        source: DrawScope.(Rect) -> Unit,
    ) {
        render(index, target, source)
    }

    internal fun draw(
        target: DrawScope,
        index: Int,
        source: DrawScope.(Rect) -> Unit,
    ) {
        if (domains[index].isEmpty) return
        val layer = render(index, target, source)
        with(target) {
            (val left, val top, val right, val bottom) = domains[index]
            clipRect(left, top, right, bottom) {
                drawLayer(layer)
            }
        }
    }

    internal fun drawDirectly(target: DrawScope, index: Int) {
        val selected = aliases[index]
        check(directDrawing[selected])
        val domain = domains[index]
        if (domain.isEmpty) return
        layers.remove(selected)?.let { layer ->
            context().releaseGraphicsLayer(layer)
            outputVersions[selected] = 0L
        }
        (val left, val top, val right, val bottom) = checkNotNull(requests[selected])
        observeNode.observe(selected) {
            with(target) {
                clipRect(domain.left, domain.top, domain.right, domain.bottom) {
                    clipRect(left, top, right, bottom) {
                        withSurfaceDrawScope { surface ->
                            drawNode(selected, surface) { error("Direct drawing has no source") }
                        }
                    }
                }
            }
        }
    }

    private fun render(
        index: Int,
        target: DrawScope,
        source: DrawScope.(Rect) -> Unit,
    ): GraphicsLayer {
        val selected = aliases[index]
        if (selected != index) return render(selected, target, source)
        val node = graph[index]
        prepareInputs(index, target, source)
        val key = currentOutputKey(index)
        val layer = layers[index]
        if (!dirtyNodes[index] && layer != null && outputKeys[index] == key && inputsMatch(index)) {
            return layer
        }
        val outputLayer = layer ?: context().createGraphicsLayer().also { layers[index] = it }
        val strategy =
            when (node) {
                is RenderImageNode.SurfaceClip,
                is RenderImageNode.ShapeClip,
                is RenderImageNode.Clip,
                is RenderImageNode.Transform -> Auto
                is RenderImageNode.Paint -> node.compositingStrategy
                is RenderImageNode.Composite -> if (node.blendMode == SrcOver) Auto else Offscreen
                is RenderImageNode.Primitive<*> -> node.primitive.compositingStrategy
                else -> Offscreen
            }
        // Geometry wrappers and associative SrcOver composition preserve their children's
        // isolation and recorded clipping commands.
        outputLayer.compositingStrategy = strategy
        outputLayer.clip = false
        val request =
            if (node is RenderImageNode.Process) checkNotNull(filterRequests[index])
            else requests[index]!!
        val placement = storageOrigins[index]
        outputLayer.topLeft = IntOffset(unpackInt1(placement), unpackInt2(placement))
        outputLayer.alpha = 1f
        outputLayer.blendMode = SrcOver
        val dimensions = storageSizes[index]
        val storage = IntSize(unpackInt1(dimensions), unpackInt2(dimensions))
        val passes = filterPlans[index]?.passes.orEmpty()
        observeNode.observe(index) {
            if (passes.isEmpty()) {
                outputLayer.renderEffect = null
                recordImage(index, outputLayer, storage, request, null, source)
            } else {
                val owned =
                    if (passes.size > 1) {
                        effectLayers.getOrPut(index) { mutableListOf() }
                    } else null
                var input: GraphicsLayer? = null
                passes.fastForEachIndexed { passIndex, pass ->
                    val output =
                        if (passIndex == passes.lastIndex) outputLayer
                        else {
                            checkNotNull(owned)
                            (owned.getOrNull(passIndex)
                                    ?: context().createGraphicsLayer().also { owned += it })
                                .apply {
                                    compositingStrategy = Offscreen
                                    clip = false
                                    topLeft = outputLayer.topLeft
                                }
                        }
                    output.renderEffect = pass.effect
                    // Source storage and each sampled intermediate retain complete texels. Visible
                    // output clipping and finite source policies are applied independently.
                    recordImage(
                        index,
                        output,
                        storage,
                        pass.inputBounds.pixelAligned(),
                        input,
                        source,
                    )
                    input = output
                }
            }
        }
        outputKeys[index] = key
        inputVersions[index] = inputSnapshot(index)
        outputVersions[index] = nextOutputVersion++
        recordingCounts[index]++
        dirtyNodes[index] = false
        return outputLayer
    }

    private fun recordImage(
        index: Int,
        layer: GraphicsLayer,
        storage: IntSize,
        request: Rect,
        input: GraphicsLayer?,
        source: DrawScope.(Rect) -> Unit,
    ) {
        layer.record(scope.density, scope.layoutDirection, storage) {
            translate(-layer.topLeft.x.toFloat(), -layer.topLeft.y.toFloat()) {
                clipRect(request.left, request.top, request.right, request.bottom) {
                    withSurfaceDrawScope { surface ->
                        if (input != null) drawLayer(input) else drawNode(index, surface, source)
                    }
                }
            }
        }
    }

    private inline fun DrawScope.withSurfaceDrawScope(draw: (DrawScope) -> Unit) {
        val surface =
            object : DrawScope by this {
                override val size: Size
                    get() = scope.size
            }
        val previousSize = drawContext.size
        drawContext.size = scope.size
        try {
            draw(surface)
        } finally {
            drawContext.size = previousSize
        }
    }

    private fun prepareInputs(index: Int, target: DrawScope, source: DrawScope.(Rect) -> Unit) {
        val node = graph[index]
        fun prepareNode(id: Int) {
            val selected = aliases[id]
            if (bypassSourceRecording && mipPyramids.readsLayer(selected)) return
            if (inlineDrawing[selected]) prepareInputs(selected, target, source)
            else render(selected, target, source)
        }
        when (node) {
            is RenderImageNode.Isolation -> prepareNode(node.input)
            is RenderImageNode.DrawWithContent -> prepareNode(node.input)
            is RenderImageNode.SurfaceClip -> prepareNode(node.input)
            is RenderImageNode.ShapeClip -> prepareNode(node.input)
            is RenderImageNode.Paint -> node.input?.let(::prepareNode)
            is RenderImageNode.Process ->
                if (!inlinedSources[index]) prepareNode(filterInputs[index])
            is RenderImageNode.Composite -> {
                prepareNode(node.destination)
                prepareNode(node.source)
            }
            is RenderImageNode.Mask -> {
                prepareNode(node.input)
                prepareNode(node.mask)
            }
            is RenderImageNode.Clip -> prepareNode(node.input)
            is RenderImageNode.Transform -> prepareNode(node.input)
            is RenderImageNode.Primitive<*> ->
                node.inputs.forEach {
                    if (requests[it.image.index] != null) prepareNode(it.image.index)
                }
            else -> Unit
        }
    }

    private fun DrawScope.drawNode(
        index: Int,
        ds: DrawScope,
        source: DrawScope.(Rect) -> Unit,
    ) {
        val request =
            if (graph[index] is RenderImageNode.Process) checkNotNull(filterRequests[index])
            else checkNotNull(requests[index])
        fun drawImage(id: Int, alpha: Float = 1f, mode: BlendMode = SrcOver) {
            val selected = aliases[id]
            val isolated = alpha != 1f || mode != SrcOver
            val canvas = drawContext.canvas
            if (isolated) {
                val paint = compositePaint ?: Paint().also { compositePaint = it }
                paint.alpha = alpha
                paint.blendMode = mode
                canvas.saveLayer(checkNotNull(requests[id]), paint)
            }
            (val left, val top, val right, val bottom) = checkNotNull(requests[id])
            try {
                clipRect(left, top, right, bottom) {
                    if (inlineDrawing[selected]) drawNode(selected, ds, source)
                    else drawLayer(layers.getValue(selected))
                }
            } finally {
                if (isolated) canvas.restore()
            }
        }
        when (val node = graph[index]) {
            RenderImageNode.Source -> source(request)
            RenderImageNode.Empty -> Unit
            is RenderImageNode.DeferredPrimitive ->
                error("Primitive declarations resolve before drawing")
            is RenderImageNode.Isolation -> drawImage(node.input)
            is RenderImageNode.DrawWithContent ->
                node.draw(
                    ds,
                    { drawImage(node.input) },
                    BackdropRoom(scope.size, extension),
                )
            is RenderImageNode.SurfaceClip -> {
                (val left, val top, val right, val bottom) = surfaceRegion
                clipToExtendedShape(
                    scope.shape,
                    scope.size,
                    BackdropExtension(
                        -left,
                        -top,
                        right - scope.size.width,
                        bottom - scope.size.height,
                    ),
                    outlinePath,
                ) {
                    drawImage(node.input)
                }
            }
            is RenderImageNode.ShapeClip -> {
                val canvas = drawContext.canvas
                canvas.save()
                canvas.clipOutline(
                    node.shape.createOutline(
                        scope.size,
                        scope.layoutDirection,
                        scope.density,
                    ),
                    outlinePath,
                )
                drawImage(node.input)
                canvas.restore()
            }
            is RenderImageNode.Paint -> {
                node.input?.let { drawImage(it) }
                if (node.surfaceClip) {
                    (val left, val top, val right, val bottom) = surfaceRegion
                    clipToExtendedShape(
                        scope.shape,
                        scope.size,
                        BackdropExtension(
                            -left,
                            -top,
                            right - scope.size.width,
                            bottom - scope.size.height,
                        ),
                        outlinePath,
                    ) {
                        node.draw(ds, BackdropRoom(scope.size, extension))
                    }
                } else node.draw(ds, BackdropRoom(scope.size, extension))
            }
            is RenderImageNode.Process ->
                if (inlinedSources[index]) source(request) else drawImage(filterInputs[index])
            is RenderImageNode.Composite -> {
                drawImage(node.destination)
                drawImage(node.source, node.alpha, node.blendMode)
            }
            is RenderImageNode.Mask -> {
                drawImage(node.input)
                drawImage(
                    node.mask,
                    mode = if (node.inverse) DstOut else DstIn,
                )
            }
            is RenderImageNode.Clip -> clipPath(node.path) { drawImage(node.input) }
            is RenderImageNode.Transform ->
                withTransform({ transform(node.matrix) }) {
                    drawImage(node.input)
                }
            is RenderImageNode.Primitive<*> -> {
                val primitiveContext = primitiveContexts[index]
                if (primitiveContext != null) {
                    if (primitives[index] == null || index in primitiveNeedsPrepare)
                        preparePrimitive(index, node, primitiveContext)
                    primitiveContext.beginDraw()
                    try {
                        (val left, val top, val right, val bottom) =
                            primitiveContext.requestedBounds
                        clipRect(
                            left,
                            top,
                            right,
                            bottom,
                        ) {
                            primitives.getValue(index).draw(ds, node, primitiveContext)
                        }
                    } finally {
                        primitiveContext.drawing = false
                    }
                }
            }
        }
    }

    private fun request(index: Int, rect: Rect) {
        validate(rect)
        requests[index] = requests[index]?.let { union(it, rect) } ?: rect
    }

    private fun closePrimitives() {
        val failures = FailureCollector()
        for (index in primitives.keys.toList()) {
            failures.run { primitives.remove(index)!!.close() }
        }
        failures.throwIfFailed()
    }

    /** Releases recorded layers and refreshes primitives while retaining resolved geometry. */
    public fun refresh() {
        frameReady = false
        if (layers.isNotEmpty()) {
            val graphics = context()
            layers.values.forEach(graphics::releaseGraphicsLayer)
            layers.clear()
        }
        effectLayers.values.forEach { owned ->
            owned.fastForEach { context().releaseGraphicsLayer(it) }
        }
        effectLayers.clear()
        dirtyNodes.fill(true)
        outputKeys.fill(null)
        outputVersions.fill(0L)
        inputVersions.fill(null)
        primitives.forEach { [index, instance] ->
            instance.refresh()
            primitiveNeedsPrepare += index
        }
        mipPyramids.refresh()
    }

    /** Releases renderer-owned resources. Resolve a declaration before using the renderer again. */
    public override fun close() {
        resolved = false
        frameReady = false
        val failures = FailureCollector()
        if (layers.isNotEmpty()) {
            failures.run {
                val graphics = context()
                layers.values.forEach { layer ->
                    failures.run { graphics.releaseGraphicsLayer(layer) }
                }
            }
            layers.clear()
        }
        effectLayers.values.forEach { owned ->
            owned.fastForEach { layer ->
                failures.run { context().releaseGraphicsLayer(layer) }
            }
        }
        effectLayers.clear()
        failures.run { closePrimitives() }
        failures.run { mipPyramids.close() }
        primitiveContexts.clear()
        primitiveNeedsPrepare.clear()
        effects.values.forEach { effect -> failures.run { effect.reset() } }
        effects.clear()
        filterPlans.fill(null)
        filterRequests.fill(null)
        inverseTransforms.fill(null)
        dirtyNodes.fill(false)
        recordingCounts.fill(0L)
        outputKeys.fill(null)
        outputVersions.fill(0L)
        inputVersions.fill(null)
        resolvedScope = null
        graph = emptyList()
        interactionFrame.clear()
        extension = None
        visible = Zero
        failures.throwIfFailed()
    }
}

private fun union(a: Rect, b: Rect): Rect {
    if (a.isEmpty) return b
    if (b.isEmpty || a === b) return a
    val left = minOf(a.left, b.left)
    val top = minOf(a.top, b.top)
    val right = maxOf(a.right, b.right)
    val bottom = maxOf(a.bottom, b.bottom)
    return when {
        a.hasBounds(left, top, right, bottom) -> a
        b.hasBounds(left, top, right, bottom) -> b
        else -> Rect(left, top, right, bottom)
    }
}

// Raw-bit comparisons retain the union's signed-zero coordinates when reusing immutable bounds.
private fun Rect.hasBounds(left: Float, top: Float, right: Float, bottom: Float): Boolean =
    this.left.toRawBits() == left.toRawBits() &&
        this.top.toRawBits() == top.toRawBits() &&
        this.right.toRawBits() == right.toRawBits() &&
        this.bottom.toRawBits() == bottom.toRawBits()

private fun validate(rect: Rect) {
    require(
        rect.hasFiniteEdges && rect.hasFiniteSize && rect.isOrdered,
    ) {
        "Invalid render bounds: $rect"
    }
}

private fun intersection(a: Rect, b: Rect): Rect {
    val left = maxOf(a.left, b.left)
    val top = maxOf(a.top, b.top)
    return Rect(
        left,
        top,
        maxOf(left, minOf(a.right, b.right)),
        maxOf(top, minOf(a.bottom, b.bottom)),
    )
}

internal fun interface NodeObserver {
    fun observe(index: Int, block: () -> Unit)
}
