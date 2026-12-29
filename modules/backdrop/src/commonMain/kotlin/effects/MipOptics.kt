package top.ltfan.m3x.backdrop.effects

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import top.ltfan.m3x.backdrop.BackdropBlurFill
import top.ltfan.m3x.backdrop.BackdropDownsample
import top.ltfan.m3x.backdrop.BackdropEdgeBleed
import top.ltfan.m3x.backdrop.BackdropFace
import top.ltfan.m3x.backdrop.BackdropGeometry
import top.ltfan.m3x.backdrop.BackdropImage
import top.ltfan.m3x.backdrop.BackdropImageInput
import top.ltfan.m3x.backdrop.BackdropImageScope
import top.ltfan.m3x.backdrop.BackdropLens
import top.ltfan.m3x.backdrop.BackdropPrimitive
import top.ltfan.m3x.backdrop.BackdropPrimitiveContext
import top.ltfan.m3x.backdrop.BackdropPrimitiveDrawContext
import top.ltfan.m3x.backdrop.BackdropPrimitiveInput
import top.ltfan.m3x.backdrop.BackdropPrimitiveRenderer
import top.ltfan.m3x.backdrop.BackdropRenderResources
import top.ltfan.m3x.backdrop.BackdropSampling
import top.ltfan.m3x.backdrop.PrimitiveContext
import top.ltfan.m3x.backdrop.PrimitiveResources
import top.ltfan.m3x.backdrop.RenderImageNode
import top.ltfan.m3x.backdrop.RuntimeShader
import top.ltfan.m3x.backdrop.RuntimeShaderCacheImpl
import top.ltfan.m3x.backdrop.VersionedBackdropImageInput
import top.ltfan.m3x.backdrop.highlight.HighlightRenderHost
import top.ltfan.m3x.backdrop.highlight.HighlightSdfField
import top.ltfan.m3x.backdrop.highlight.HighlightSdfPreparation
import top.ltfan.m3x.backdrop.highlight.bindHighlightColorSpace
import top.ltfan.m3x.backdrop.interaction.InteractionLighting
import top.ltfan.m3x.backdrop.internal.BoundaryGeometry
import top.ltfan.m3x.backdrop.internal.BoundaryGeometryCache
import top.ltfan.m3x.backdrop.internal.FailureCollector
import top.ltfan.m3x.backdrop.internal.MipReplay
import top.ltfan.m3x.backdrop.internal.RecordedMipAtlas
import top.ltfan.m3x.backdrop.internal.RecordedMipMatte
import top.ltfan.m3x.backdrop.internal.SourceBoundaryShader
import top.ltfan.m3x.backdrop.internal.createRuntimeShaderEffect
import top.ltfan.m3x.backdrop.internal.matchesMipBase
import top.ltfan.m3x.backdrop.internal.nestedRenderEffectsMaterialize
import top.ltfan.m3x.backdrop.internal.pixelAligned
import top.ltfan.m3x.backdrop.internal.recordSurfaceLayer
import top.ltfan.m3x.backdrop.internal.renderRuntimeShaderImage
import top.ltfan.m3x.backdrop.isRuntimeShaderSupported
import top.ltfan.m3x.backdrop.runSynchronousSuspend
import top.ltfan.m3x.backdrop.scaleFor
import top.ltfan.m3x.backdrop.shadow.Shadow
import top.ltfan.m3x.backdrop.shadow.outerShadowBounds

/**
 * Prepares the built-in clamp programs for glass controls and panels on Skiko. Safe to call from a
 * worker. Destination-specific GPU pipelines are created by the rendering backend. Android prepares
 * source strings and owns compilation in each mutable runtime shader.
 */
public fun prepareGlassShaders() {
    if (!isRuntimeShaderSupported()) return
    SourceBoundaryShader.prepare()
    GlassPrograms.downsample.prepare()
    GlassPrograms.analytic.prepare()
    GlassPrograms.continuousField.prepare()
    GlassPrograms.pathField.prepare()
    GlassPrograms.pagedField.prepare()
    GlassPrograms.pageSearch.prepare()
    GlassPrograms.mergeFields.prepare()
    if (nestedRenderEffectsMaterialize) {
        GlassPrograms.shadowField.prepare()
        GlassPrograms.path.prepare()
        GlassPrograms.singlePath.prepare()
    } else {
        GlassPrograms.replayPath.prepare()
        GlassPrograms.replaySinglePath.prepare()
    }
    GlassPrograms.opticalBake.prepare()
    GlassPrograms.cachedField.prepare()
}

private const val Mip13TapInnerOffset = 1f
internal const val Mip13TapOuterOffset = 2f
private const val Mip13TapCenterWeight = .10546875f
private const val Mip13TapInnerWeight = 0.09020996f
private const val Mip13TapDiagonalWeight = 0.0770874f
private const val Mip13TapOuterWeight = 0.05633545f
private const val GlassAberrationAngle = .7f

/**
 * Applies the optical sequence.
 *
 * Runtime-shader backends use one fused pass backed by a 13-tap source-coordinate pyramid whose
 * depth follows [blurRadius] and [blurFill]. The [edgeBleed] transfer reads the deepest packed
 * level. A [finish] replaces the current image with the completed surface, including its shadow.
 * Without runtime shader support the default operation resolves only [blurRadius].
 */
internal fun BackdropImageScope.mipOptics(
    input: BackdropImage,
    blurRadius: Float,
    edgeTreatment: TileMode = TileMode.Clamp,
    lens: BackdropLens,
    blurFill: BackdropBlurFill,
    edgeBleed: BackdropEdgeBleed,
    face: BackdropFace,
    finish: BackdropGlassFinish? = null,
    downsample: BackdropDownsample = BackdropDownsample.Full,
) {
    if (!isRuntimeShaderSupported()) {
        require(finish == null) { "Glass completion requires runtime shaders" }
        effects { blur(blurRadius) }
        return
    }
    val resolvedFill = blurFill.takeUnless { it == BackdropBlurFill.None }
    val resolvedEdge = edgeBleed.takeUnless { it == BackdropEdgeBleed.None }
    val maxFillRadius = (resolvedFill?.radius?.value ?: 0f) * density.density
    val edge =
        resolvedEdge?.resolve(
            size.minDimension / density.density,
        )
    // The shader skips the edge transfer without a positive height and opacity, so an inactive
    // edge must not reserve pyramid levels or capture margin.
    val edgeActive = edge != null && edge.opacity > 0f && edge.height.value > 0f
    // The edge transfer reads a far larger radius than the main blur. Reserving its complete
    // 13-tap reach would inflate the capture past any window, so the pyramid stops at the main
    // blur and fill depth and the edge sample reads the deepest packed level.
    val scale = downsample.scaleFor(size.minDimension / density.density)
    val maximumLod = mipLod(max(blurRadius, maxFillRadius) * scale)
    val mipSupport = 4.5f * (2f.pow(ceil(maximumLod)) - 1f) / scale
    (val innerAmount, val outerAmount) = lens.resolve(size.minDimension / density.density)
    val directionScale = lensDirectionBound(lens.depthEffect)
    val lensSupport =
        max(
            abs(innerAmount.value * density.density),
            abs(outerAmount.value * density.density),
        ) * directionScale
    val edgeSupport = if (edgeActive) abs(edge.amount.value * density.density) else 0f
    val chromaticSupport =
        if (lens.chromaticAberration)
            lens.chromaticAberrationAmount.value * density.density * directionScale + 1f
        else 0f
    val support =
        max(2f, mipSupport + max(lensSupport, edgeSupport) + chromaticSupport + 2f / scale)
    val surface = Rect(Offset.Zero, size)
    val sampling = BackdropSampling { output ->
        if (finish == null) output.inflate(support) else surface.inflate(support)
    }
    if (finish != null) replace(image {})
    deferredPrimitive(listOf(input)) { geometry ->
        val minimumDimensionDp = geometry.size.minDimension / geometry.density.density
        val resolution =
            MipOpticsResolution.resolve(
                lens = lens,
                blurFill = resolvedFill,
                edgeBleed = resolvedEdge,
                minimumDimensionDp = minimumDimensionDp,
                density = geometry.density.density,
            )
        RenderImageNode.Primitive(
            MipOpticsPrimitive(
                blurRadius = blurRadius,
                edgeTreatment = edgeTreatment,
                resolution = resolution,
                face = face.resolveLuminanceRollOff(minimumDimensionDp),
                boundaryCache = boundaryGeometryCache,
                maximumLod = maximumLod,
                scale = scale,
                finish = finish,
            ),
            listOf(BackdropPrimitiveInput(input, sampling)),
        )
    }
}

private data class ResolvedEdgeBleed(
    val height: Dp,
    val amount: Dp,
    val blurRadius: Dp,
    val opacity: Float,
    val face: BackdropFace,
    val useDarkenBlending: Boolean,
)

private fun BackdropEdgeBleed.resolve(minimumDimensionDp: Float) =
    when (profile) {
        BackdropEdgeBleed.Profile.Custom ->
            ResolvedEdgeBleed(
                height,
                amount,
                blurRadius,
                opacity,
                face.resolveLuminanceRollOff(minimumDimensionDp),
                useDarkenBlending,
            )
        BackdropEdgeBleed.Profile.Regular -> {
            val extent = minimumDimensionDp.takeIf { it.isFinite() && it > 0f } ?: 48f
            val sizeProgress = ((extent - 64f) / 96f).coerceIn(0f, 1f)
            ResolvedEdgeBleed(
                height = (extent * .35f).dp,
                amount = (extent * .35f).dp,
                blurRadius = min(extent * .35f, 160f).dp,
                opacity = opacity * (if (useDarkenBlending) .5f else .8f) * sizeProgress,
                face = face.resolveLuminanceRollOff(extent),
                useDarkenBlending = useDarkenBlending,
            )
        }
    }

private fun BackdropFace.resolveLuminanceRollOff(minimumDimensionDp: Float): BackdropFace {
    val large = largeLuminanceRollOff ?: return this
    return copy(
        luminanceRollOff = if (minimumDimensionDp > 128f) large else luminanceRollOff,
        largeLuminanceRollOff = null,
    )
}

internal data class MipOpticsResolution(
    val innerHeight: Float,
    val innerAmount: Float,
    val outerHeight: Float,
    val outerAmount: Float,
    val refractionOpacity: Float,
    val fillRadius: Float,
    val lighten: Float,
    val darken: Float,
    val normal: Float,
    val edgeHeight: Float,
    val edgeAmount: Float,
    val edgeRadius: Float,
    val edgeOpacity: Float,
    val edgeFace: BackdropFace,
    val edgeDarken: Boolean,
    val chromaticAberration: Boolean,
    val aberrationAmount: Float,
    val aberrationHeight: Float,
    val aberrationAngle: Float,
    val mainBlurDistance: Float,
    val mainBlurAlpha0: Float,
    val mainBlurAlpha1: Float,
    val depthEffect: Boolean,
    val normalMix: Float,
) {
    val hasSamplingEffects: Boolean
        get() =
            fillRadius > 0f ||
                (refractionOpacity > 0f && outerHeight > 0f) ||
                (edgeOpacity > 0f && edgeHeight > 0f)

    companion object {
        fun resolve(
            lens: BackdropLens,
            blurFill: BackdropBlurFill?,
            edgeBleed: BackdropEdgeBleed?,
            minimumDimensionDp: Float,
            density: Float,
        ): MipOpticsResolution {
            (val innerHeight, val innerAmount, val outerHeight, val outerAmount, val opacity) =
                lens.resolve(minimumDimensionDp)
            val clear = lens.profile == BackdropLens.Profile.Clear
            val sizeProgress = ((minimumDimensionDp - 64f) / 96f).coerceIn(0f, 1f)
            val fill =
                blurFill?.let {
                    (
                        val radius,
                        val originalLighten = lighten,
                        val originalDarken = darken,
                        val normal) ->
                    var lighten = originalLighten.coerceIn(0f, 1f)
                    var darken = originalDarken.coerceIn(0f, 1f)
                    val sum = lighten + darken
                    if (sum > 1f) {
                        lighten /= sum
                        darken /= sum
                    }
                    FloatArray(4).also { values ->
                        values[0] = radius.value * density
                        values[1] = lighten
                        values[2] = darken
                        values[3] = normal.coerceIn(0f, 1f)
                    }
                } ?: FloatArray(4)
            val edge = edgeBleed?.resolve(minimumDimensionDp)
            return MipOpticsResolution(
                innerHeight = innerHeight.value * density,
                innerAmount = innerAmount.value * density,
                outerHeight = outerHeight.value * density,
                outerAmount = outerAmount.value * density,
                refractionOpacity = opacity,
                fillRadius = fill[0],
                lighten = fill[1],
                darken = fill[2],
                normal = fill[3],
                edgeHeight = (edge?.height?.value ?: 0f) * density,
                edgeAmount = (edge?.amount?.value ?: 0f) * density,
                edgeRadius = (edge?.blurRadius?.value ?: 0f) * density,
                edgeOpacity = edge?.opacity ?: 0f,
                edgeFace = edge?.face ?: BackdropFace.None,
                edgeDarken = edge?.useDarkenBlending ?: true,
                chromaticAberration = lens.chromaticAberration,
                aberrationAmount = lens.chromaticAberrationAmount.value * density,
                aberrationHeight = lens.chromaticAberrationHeight.value * density,
                aberrationAngle = GlassAberrationAngle,
                // The shader compares the normalized signed distance in dp.
                mainBlurDistance = mipMainBlurDistanceDp(minimumDimensionDp),
                mainBlurAlpha0 = if (clear) 1f else .8f * sizeProgress,
                mainBlurAlpha1 =
                    when (lens.profile) {
                        BackdropLens.Profile.Clear -> .5f
                        BackdropLens.Profile.Regular -> .8f * sizeProgress
                        BackdropLens.Profile.Custom -> .4f * sizeProgress
                    },
                depthEffect = lens.depthEffect,
                normalMix = lens.normalMix,
            )
        }
    }
}

/** Reserves one complete source region for pyramids shared by consumers of the same graph image. */
internal interface SharedMipSourcePrimitive {
    val acceptsLayer: Boolean
    val usesInteractionLights: Boolean
}

private data class MipOpticsPrimitive(
    val blurRadius: Float,
    val edgeTreatment: TileMode,
    val resolution: MipOpticsResolution,
    val face: BackdropFace,
    val boundaryCache: BoundaryGeometryCache,
    val maximumLod: Float,
    val scale: Float,
    val finish: BackdropGlassFinish?,
) : BackdropPrimitive<MipOpticsPrimitive>, SharedMipSourcePrimitive {
    // The sampled result is a single premultiplied draw. Its native effect already
    // isolates the atlas, so no second isolated image is needed to composite the result.
    override val compositingStrategy: CompositingStrategy
        get() = CompositingStrategy.Auto

    override val acceptsLayer: Boolean
        get() = edgeTreatment == TileMode.Clamp && (maximumLod > 0f || finish != null)

    override val usesInteractionLights: Boolean
        get() = finish?.lighting is InteractionLighting.Config

    override val rendererKey: Any = "glass-mip"

    override fun bounds(geometry: BackdropGeometry): Rect {
        val highlight = finish?.highlight
        val surface =
            if (highlight?.includeDiffuse == true && highlight.opacity > 0f)
                geometry.surfaceBounds.inflate(
                    highlight.width.value * geometry.density.density * 0.5333333f + 1f,
                )
            else geometry.surfaceBounds
        val shadow = finish?.shadow as? Shadow.Config ?: return surface
        (val left, val top, val right, val bottom) =
            outerShadowBounds(shadow, geometry.size, geometry.density)
        return Rect(
            min(surface.left, left),
            min(surface.top, top),
            max(surface.right, right),
            max(surface.bottom, bottom),
        )
    }

    override fun createRenderer(
        resources: BackdropRenderResources,
    ): BackdropPrimitiveRenderer<MipOpticsPrimitive> =
        MipOpticsRenderer(resources as PrimitiveResources, boundaryCache)

    fun pyramidKey(context: PrimitiveContext, storage: IntRect): BackdropMipPyramidKey {
        val geometry =
            if (finish != null)
                boundaryCache
                    .resolve(context.shape, context.size, context.layoutDirection, context.density)
                    .geometry
            else null
        val matte =
            if (geometry != null && !geometry.isAnalytic) {
                val shadow = finish?.shadow as? Shadow.Config
                with(context.density) {
                    MipMatte(
                        geometry,
                        context.outputBounds.pixelAligned().toIntRect(),
                        shadow?.radius?.toPx(),
                        if (shadow == null) Offset.Zero
                        else Offset(shadow.offset.x.toPx(), shadow.offset.y.toPx()),
                    )
                }
            } else null
        return BackdropMipPyramidKey(context.inputIdentity(0), storage, matte, scale)
    }

    /**
     * The inclusive level span this consumer reads. Levels below the smallest sampled LOD are
     * produced by the chain but never packed, because no shader stage samples them.
     */
    fun levelSpan(context: BackdropPrimitiveContext): MipLevelSpan {
        val last = ceil(maximumLod).toInt()
        // The shader evaluates the same product in float; keep one guard level below an exact
        // boundary so a rounding difference cannot clamp a sample onto a blurrier level.
        val first = if (finish != null) 0 else floor(minimumLod() - 1e-4f).toInt().coerceIn(0, last)
        val output = context.requestedBounds.pixelAligned()
        val reach =
            with(resolution) {
                val innerReach =
                    abs(innerAmount) + if (chromaticAberration) abs(aberrationAmount) else 0f
                max(
                    max(innerReach, abs(outerAmount)) * lensDirectionBound(depthEffect),
                    if (edgeOpacity > 0f && edgeHeight > 0f) abs(edgeAmount) else 0f,
                ) + maximumLod * .25f + 1f
            }
        val reads =
            if (edgeTreatment == TileMode.Clamp) {
                (if (finish == null) output else Rect(Offset.Zero, context.size)).inflate(reach)
            } else null
        return MipLevelSpan(first, last, reads, output.toIntRect().size)
    }

    private fun minimumLod(): Float {
        // The main blur samples `blurRadius * blurOpacity`, and blurOpacity reaches its smallest
        // value between the two interior endpoints and the half-coverage boundary ramp.
        var radius =
            blurRadius * min(min(resolution.mainBlurAlpha0, resolution.mainBlurAlpha1), .5f)
        if (resolution.fillRadius > 0f) radius = min(radius, resolution.fillRadius)
        if (resolution.edgeOpacity > 0f && resolution.edgeHeight > 0f) {
            radius = min(radius, resolution.edgeRadius)
        }
        return mipLod(radius * scale)
    }
}

private data class MipOpticsShaderSignature(
    val separateMatte: Boolean,
    val dual: Boolean,
    val analytic: Boolean,
    val levelCapacity: Int,
    val clampOnly: Boolean,
    val chromaticAberration: Boolean,
    val hasSamplingEffects: Boolean,
    val edge: Boolean,
    val finish: GlassFinishVariant?,
)

internal data class BackdropMipPyramidKey(
    val source: Any,
    val storage: IntRect,
    val matte: MipMatte?,
    val scale: Float = 1f,
)

/** The inclusive source LOD range one pyramid entry has to produce and pack. */
internal data class MipLevelSpan(
    val first: Int,
    val last: Int,
    val reads: Rect?,
    val output: IntSize,
) {
    fun union(other: MipLevelSpan): MipLevelSpan =
        MipLevelSpan(
            min(first, other.first),
            max(last, other.last),
            if (reads == null || other.reads == null) null
            else
                Rect(
                    min(reads.left, other.reads.left),
                    min(reads.top, other.reads.top),
                    max(reads.right, other.reads.right),
                    max(reads.bottom, other.reads.bottom),
                ),
            IntSize(max(output.width, other.output.width), max(output.height, other.output.height)),
        )
}

/**
 * Renderer-scoped source-coordinate pyramids shared by every consumer of the same graph input.
 * Resolution reserves the complete requested level set before drawing, so consumers with different
 * blur radii reuse one pyramid. Entries rebuild when their source version, storage or level span
 * changes and are released as soon as a later resolution stops requesting them.
 */
internal class BackdropMipPyramidPool(private val context: () -> GraphicsContext) {
    private val shaders = RuntimeShaderCacheImpl()
    private val entries = mutableMapOf<BackdropMipPyramidKey, BackdropMipPyramid>()
    private val reservedLevels = mutableMapOf<BackdropMipPyramidKey, MipLevelSpan>()
    private var directSource: SamplingSource? = null
    private var directIndex = -1
    private var stackWindow: IntRect? = null
    private val shared =
        mutableMapOf<
            BackdropMipPyramidKey,
            Pair<SamplingGrid, SharedRecordings.Lease<BackdropMipPyramid>>,
        >()

    fun readsLayer(index: Int): Boolean = directSource != null && directIndex == index

    fun bind(index: Int, source: SamplingSource?): Boolean {
        val previousWindow = stackWindow
        stackWindow =
            if (source?.stack != null && (nestedRenderEffectsMaterialize || replay != null)) {
                val key = reservedLevels.keys.singleOrNull()
                if (key != null && key.source == index && key.matte != null) planWindow(key, source)
                else null
            } else null
        val selected =
            source
                ?.takeIf { (val domain = bounds, val offset, val mode, val stack) ->
                    if (stack != null) return@takeIf stackWindow != null
                    (nestedRenderEffectsMaterialize || replay != null) &&
                        reservedLevels.keys.any { it.source == index } &&
                        reservedLevels.keys.all { (val source, val storage) ->
                            if (source != index) true
                            else {
                                val window = storage.translate(-offset).toRect()
                                (mode == TileMode.Decal ||
                                    domain.intersect(window) == window ||
                                    (nestedRenderEffectsMaterialize &&
                                        domain.intersect(window).contains(window.center)))
                            }
                        }
                }
                ?.let { if (nestedRenderEffectsMaterialize) it.copy(revision = 0) else it }
        if (selected == directSource && index == directIndex && previousWindow == stackWindow)
            return false
        directSource = selected
        directIndex = index
        return true
    }

    private fun planWindow(key: BackdropMipPyramidKey, input: SamplingSource): IntRect? {
        val span = reservedLevels.getValue(key)
        val step = samplingStride(span.last, key.scale) ?: return null
        val requested = key.storage.translate(-input.offset)
        if (
            step > min(requested.width, requested.height) ||
                !input.bounds.contains(requested.toRect().center)
        )
            return null
        val old =
            shared[samplingKey(key)]?.first?.takeIf {
                (val layer, val epoch, val sharedSpan = span, val scale, val stack) ->
                stack != null &&
                    layer === input.layer &&
                    scale == key.scale &&
                    sharedSpan.last == span.last &&
                    epoch == input.epoch
            }
        val window = samplingWindow(requested, old?.window, step)
        // Android packs the matte beside the levels. Replay uses an independent mask.
        val sampled = window.size.sampledSize(key.scale)
        val output = checkNotNull(key.matte).output
        if (max(sampled.width, sampled.height) * 2 + max(output.width, output.height) > 16384)
            return null
        return window
    }

    private fun sharedPyramid(
        key: BackdropMipPyramidKey,
        source: BackdropImageInput,
        draw: BackdropPrimitiveDrawContext,
        span: MipLevelSpan,
        input: SamplingSource,
    ): BackdropMipPyramid {
        val storage = key.storage
        val graphics = context()
        val window = stackWindow
        val region = window?.translate(input.offset) ?: storage
        val levels = if (window == null) span else span.copy(reads = null, output = window.size)
        val grid =
            SamplingGrid(
                input.layer,
                graphics,
                input.epoch,
                input.bounds,
                window ?: storage.translate(-input.offset),
                key.matte.takeIf { window == null },
                input.mode == TileMode.Clamp,
                levels.copy(
                    reads =
                        levels.reads?.translate(-storage.left.toFloat(), -storage.top.toFloat()),
                ),
                draw.density.density,
                draw.density.fontScale,
                draw.layoutDirection,
                replay,
                input.revision,
                key.scale,
                input.stack,
            )
        val previous = shared[key]
        if (previous?.first == grid) return previous.second.value
        val backing = input.recordings.find { it.covers(grid) } ?: grid
        val lease =
            input.recordings.acquire(backing) {
                val pyramid =
                    BackdropMipPyramid(
                        RuntimeShaderCacheImpl(),
                        graphics::createGraphicsLayer,
                        graphics::releaseGraphicsLayer,
                        replay,
                        matte = grid.matte,
                        grid = grid,
                        scale = key.scale,
                    )
                try {
                    pyramid.update(input.revision, levels, source, draw, region)
                    pyramid
                } catch (failure: Throwable) {
                    pyramid.release()
                    throw failure
                }
            }
        shared[key] = grid to lease
        previous?.second?.close()
        entries.remove(key)?.release()
        return lease.value
    }

    fun sampleOffset(key: BackdropMipPyramidKey): Offset {
        val [requested, lease] = shared[key] ?: return Offset.Zero
        (val offset, val fraction) = checkNotNull(directSource)
        val origin =
            if (requested.stack == null) requested.window.topLeft else key.storage.topLeft - offset
        val delta = origin - checkNotNull(lease.value.grid).window.topLeft
        return Offset(delta.x.toFloat(), delta.y.toFloat()) - fraction
    }

    private var resolvingLevels: MutableMap<BackdropMipPyramidKey, MipLevelSpan>? = null

    val buildCount: Int
        get() = entries.values.sumOf(BackdropMipPyramid::buildCount)

    var replay: MipReplay? = null
        set(value) {
            if (field === value) return
            field = value
            syncReservations()
        }

    // The target can change after resolution. Retain the original keys for bitmap rendering.
    private val replayLevels = mutableMapOf<BackdropMipPyramidKey, MipLevelSpan>()
    private val activeLevels
        get() = if (replay == null) reservedLevels else replayLevels

    fun samplingKey(key: BackdropMipPyramidKey): BackdropMipPyramidKey =
        if (replay == null || key.matte == null) key else key.copy(matte = null)

    private fun syncReservations() {
        replayLevels.clear()
        if (replay != null)
            for ([key, span] in reservedLevels) {
                val active = samplingKey(key)
                replayLevels[active] = replayLevels[active]?.union(span) ?: span
            }
        prune(activeLevels)
    }

    val hasReservations: Boolean
        get() = reservedLevels.isNotEmpty()

    val entryCount: Int
        get() = entries.size

    fun beginResolve() {
        check(resolvingLevels == null) { "A mip resolution is already in progress" }
        resolvingLevels = mutableMapOf()
    }

    fun reserve(key: BackdropMipPyramidKey, span: MipLevelSpan) {
        val reservations = resolvingLevels ?: reservedLevels
        reservations[key] = reservations[key]?.union(span) ?: span
        if (resolvingLevels == null) syncReservations()
    }

    fun endResolve() {
        val resolving = checkNotNull(resolvingLevels) { "No mip resolution is active" }
        resolvingLevels = null
        reservedLevels.keys.retainAll(resolving.keys)
        reservedLevels.putAll(resolving)
        syncReservations()
    }

    private fun prune(resolving: Map<BackdropMipPyramidKey, MipLevelSpan>) {
        // A stack owns one lease across geometry changes. bind checks the new input and
        // sharedPyramid checks the full source grid before the lease can be sampled again.
        val next = resolving.keys.singleOrNull()
        val old = shared.keys.singleOrNull()
        if (
            old != null &&
                next != null &&
                old != next &&
                (next.matte != null || replay != null) &&
                old.source == next.source &&
                shared.getValue(old).first.stack != null
        ) {
            shared[next] = checkNotNull(shared.remove(old))
        }
        for (key in shared.keys.toList()) {
            if (key !in resolving) shared.remove(key)?.second?.close()
        }
        val iterator = entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.key in resolving) continue
            val pyramid = entry.value
            iterator.remove()
            pyramid.release()
        }
    }

    fun acquire(
        key: BackdropMipPyramidKey,
        source: BackdropImageInput,
        context: BackdropPrimitiveDrawContext,
        storage: IntRect,
        fallbackSpan: MipLevelSpan,
    ): BackdropMipPyramid {
        val span = activeLevels[key] ?: fallbackSpan
        val input = directSource
        if (input != null && key.source == directIndex)
            return sharedPyramid(key, source, context, span, input)
        shared.remove(key)?.second?.close()
        val sourceVersion =
            (source as? VersionedBackdropImageInput)?.contentVersion ?: Long.MIN_VALUE
        val cached = entries[key]
        if (cached != null && cached.replay !== replay) {
            entries.remove(key)
            cached.release()
        }
        val entry =
            entries[key]
                ?: BackdropMipPyramid(
                        shaders,
                        this::createLayer,
                        this::releaseLayer,
                        replay,
                        key.matte,
                        scale = key.scale,
                    )
                    .also {
                        entries[key] = it
                    }
        try {
            entry.update(sourceVersion, span, source, context, storage)
            return entry
        } catch (failure: Throwable) {
            entries.remove(key)
            try {
                entry.release()
            } catch (cleanup: Throwable) {
                failure.addSuppressed(cleanup)
            }
            throw failure
        }
    }

    fun refresh() = releaseEntries(releaseShaders = false)

    fun clear() = releaseEntries(releaseShaders = true)

    fun close() = clear()

    private fun releaseEntries(releaseShaders: Boolean) {
        val failures = FailureCollector()
        shared.values.forEach { failures.run { it.second.close() } }
        shared.clear()
        stackWindow = null
        directSource = null
        directIndex = -1
        entries.values.forEach { failures.run { it.release() } }
        entries.clear()
        reservedLevels.clear()
        replayLevels.clear()
        resolvingLevels = null
        if (releaseShaders) shaders.clear()
        failures.throwIfFailed()
    }

    private fun createLayer(): GraphicsLayer = context().createGraphicsLayer()

    private fun releaseLayer(layer: GraphicsLayer) = context().releaseGraphicsLayer(layer)
}

/**
 * The retained graph a pyramid keeps referencing. Layer-referenced pyramids only rebuild when this
 * identity, the recorded geometry or the source layer's own size and effect change.
 */
private class RetainedPyramidSource(
    private val layer: GraphicsLayer,
    private val storage: IntRect,
    private val surfaceSize: Size,
    private val density: Density,
    private val layoutDirection: LayoutDirection,
) {
    private val layerSize = layer.size
    private val layerEffect = layer.renderEffect

    fun matches(
        layer: GraphicsLayer,
        storage: IntRect,
        context: BackdropPrimitiveDrawContext,
    ): Boolean =
        this.layer === layer &&
            layerSize == layer.size &&
            layerEffect === layer.renderEffect &&
            this.storage == storage &&
            surfaceSize == context.size &&
            density == context.density &&
            layoutDirection == context.layoutDirection

    constructor(
        layer: GraphicsLayer,
        storage: IntRect,
        context: BackdropPrimitiveDrawContext,
    ) : this(layer, storage, context.size, context.density, context.layoutDirection)
}

internal class BackdropMipPyramid(
    private val shaders: RuntimeShaderCacheImpl,
    private val createLayer: () -> GraphicsLayer,
    private val releaseLayer: (GraphicsLayer) -> Unit,
    val replay: MipReplay? = null,
    val matte: MipMatte? = null,
    val grid: SamplingGrid? = null,
    private val scale: Float = 1f,
) {
    var replayAtlas: RecordedMipAtlas? = null
        private set

    private var base: GraphicsLayer? = null
    private val levels = mutableListOf<GraphicsLayer>()
    private var atlas: GraphicsLayer? = null
    private var builtVersion = Long.MIN_VALUE
    private var allocatedLevels = 0
    private var previousSource: ImageBitmap? = null
    private var retainedSource: RetainedPyramidSource? = null

    var buildCount = 0
        private set

    var levelRects: List<MipTile> = emptyList()
        private set

    /** The source LOD packed into [levelRects] first; lower levels stay out of the atlas. */
    var firstLevel: Int = 0
        private set

    var atlasLayer: GraphicsLayer? = null
        private set

    var atlasBitmap: ImageBitmap? = null
        private set

    fun update(
        sourceVersion: Long,
        span: MipLevelSpan,
        source: BackdropImageInput,
        context: BackdropPrimitiveDrawContext,
        storage: IntRect,
    ) {
        val lastLevel = span.last
        val first = span.first.coerceIn(0, lastLevel)
        val baseSize = storage.size.sampledSize(scale)
        val chain = mipLevelSizes(baseSize, lastLevel)
        val rects =
            packMipAtlas(
                chain,
                first,
                span.reads
                    ?.translate(-storage.left.toFloat(), -storage.top.toFloat())
                    ?.toTexels(storage.size, baseSize),
                span.output,
            )
        if (allocatedLevels == chain.size && firstLevel == first && levelRects == rects) {
            // Every recorded level references the source layer instead of its pixels, so a source
            // update propagates through the retained graph without re-recording any display list.
            if (nestedRenderEffectsMaterialize) {
                val layer = (source as? VersionedBackdropImageInput)?.sourceLayer
                if (layer != null && retainedSource?.matches(layer, storage, context) == true)
                    return
            } else if (builtVersion == sourceVersion) {
                return
            }
        }
        if (allocatedLevels != chain.size) {
            releaseLayers()
            allocatedLevels = chain.size
        }
        if (levelRects != rects || firstLevel != first) {
            atlasBitmap = null
            previousSource = null
        }
        levelRects = rects
        firstLevel = first
        build(source, context, storage, chain, first)
        builtVersion = sourceVersion
        retainedSource =
            if (nestedRenderEffectsMaterialize && grid == null) {
                (source as? VersionedBackdropImageInput)?.sourceLayer?.let {
                    RetainedPyramidSource(it, storage, context)
                }
            } else null
    }

    fun release() {
        releaseLayers()
        levelRects = emptyList()
        allocatedLevels = 0
        firstLevel = 0
        builtVersion = Long.MIN_VALUE
    }

    fun packedSize(): IntSize {
        val size = levelRects.atlasSize()
        (val right, val bottom) = matte?.place(size) ?: return size
        return IntSize(max(size.width, right), max(size.height, bottom))
    }

    private fun build(
        source: BackdropImageInput,
        context: BackdropPrimitiveDrawContext,
        storage: IntRect,
        chain: List<IntSize>,
        packedFirstLevel: Int,
    ) {
        val baseSize = chain.first()
        val baseDomain = grid?.texels()?.toTexels(storage.size, baseSize)
        fun DrawScope.drawBase() {
            scale(
                baseSize.width.toFloat() / storage.width,
                baseSize.height.toFloat() / storage.height,
                Offset.Zero,
            ) {
                translate(-storage.left.toFloat(), -storage.top.toFloat()) {
                    if (grid == null) source.draw(this) else grid.draw(this, storage)
                }
            }
        }
        val atlasSize = packedSize()
        val tile = matte?.place(levelRects.atlasSize())
        fun DrawScope.drawMatte() {
            if (matte != null && tile != null) {
                matte.draw(
                    this,
                    tile,
                    context.shape.createOutline(
                        context.size,
                        context.layoutDirection,
                        context.density,
                    ),
                )
            }
        }
        // Record in storage-local coordinates before GPU sampling or bitmap readback.
        val baseLayer =
            if (nestedRenderEffectsMaterialize) null
            else
                (base ?: createLayer().also { base = it }).apply {
                    compositingStrategy = CompositingStrategy.Auto
                    renderEffect = null
                    blendMode = BlendMode.Src
                    clip = false
                }
        baseLayer?.recordSurfaceLayer(
            density = context.density,
            layoutDirection = context.layoutDirection,
            surfaceSize = context.size,
            topLeft = IntOffset.Zero,
            storageSize = baseSize,
            translationX = 0f,
            translationY = 0f,
        ) {
            drawBase()
        }
        val levelLayers =
            if (nestedRenderEffectsMaterialize) retainedLevels(chain.size) else emptyList()
        val replayFilters = replay?.let { mutableListOf<RuntimeShader>() }
        val sourceBitmap =
            if (nestedRenderEffectsMaterialize || replay != null) null
            else runSynchronousSuspend { checkNotNull(baseLayer).toImageBitmap() }
        // A new recording can contain the same pixels. Compare the entire padded input,
        // including motion outside the visible surface, before reusing the packed levels.
        if (sourceBitmap != null && previousSource?.matchesMipBase(sourceBitmap) == true) return
        previousSource = sourceBitmap
        buildCount++
        // Retain only the immediate predecessor until the first packed level.
        var predecessor = sourceBitmap
        val skikoLevels = mutableMapOf<Int, ImageBitmap>()
        if (packedFirstLevel == 0 && sourceBitmap != null) skikoLevels[0] = sourceBitmap
        // Android can reference the graph input directly at both L0 and the first gather.
        val regions =
            if (nestedRenderEffectsMaterialize)
                mipProducerRegions(chain, levelRects).toMutableList().apply {
                    baseDomain?.let { this[0] = this[0].intersect(it.toIntRect()) }
                }
            else chain.map { IntRect(IntOffset.Zero, it) }
        fun DrawScope.drawLevel(level: Int) {
            if (level == 0) {
                translate(
                    -regions[0].left.toFloat(),
                    -regions[0].top.toFloat(),
                ) {
                    drawBase()
                }
            } else drawLayer(levelLayers[level - 1])
        }
        for (index in 1 until chain.size) {
            val inputSize = chain[index - 1]
            val outputSize = chain[index]
            val input = regions[index - 1]
            val output = regions[index]
            val downsample =
                shaders
                    .obtainRuntimeShader(
                        "Mip13Tap.downsample.$index",
                        GlassPrograms.downsample,
                    )
                    .apply {
                        val domain = if (index == 1) baseDomain else null
                        setFloatUniform(
                            "inputTexels",
                            domain?.left ?: 0f,
                            domain?.top ?: 0f,
                            domain?.right ?: inputSize.width.toFloat(),
                            domain?.bottom ?: inputSize.height.toFloat(),
                        )
                        setFloatUniform(
                            "inputSize",
                            inputSize.width.toFloat(),
                            inputSize.height.toFloat(),
                        )
                        setFloatUniform(
                            "outputSize",
                            outputSize.width.toFloat(),
                            outputSize.height.toFloat(),
                        )
                        setFloatUniform(
                            "cropOrigins",
                            input.left.toFloat(),
                            input.top.toFloat(),
                            output.left.toFloat(),
                            output.top.toFloat(),
                        )
                        setFloatUniform(
                            "validSize",
                            output.width.toFloat(),
                            output.height.toFloat(),
                        )
                        setFloatUniform(
                            "kernelOffsets",
                            Mip13TapInnerOffset,
                            Mip13TapOuterOffset,
                        )
                        setFloatUniform(
                            "kernelWeights",
                            Mip13TapCenterWeight,
                            Mip13TapInnerWeight,
                            Mip13TapDiagonalWeight,
                            Mip13TapOuterWeight,
                        )
                    }
            if (replayFilters != null) {
                replayFilters.add(downsample)
            } else if (nestedRenderEffectsMaterialize) {
                val level = levelLayers[index - 1]
                level.compositingStrategy = CompositingStrategy.Offscreen
                level.clip = true
                level.blendMode = BlendMode.Src
                // Each layer stores the predecessor footprint and writes the result at local zero.
                val backing =
                    IntSize(max(input.width, output.width), max(input.height, output.height))
                level.record(context.density, context.layoutDirection, backing) {
                    drawLevel(index - 1)
                }
                level.renderEffect =
                    createRuntimeShaderEffect(
                        downsample,
                        "content",
                        Rect(Offset.Zero, input.size.toSize()),
                        Rect(Offset.Zero, output.size.toSize()),
                        exactBounds = true,
                    )
            } else {
                // Each output pixel gathers from the full predecessor through the child shader.
                val result =
                    renderRuntimeShaderImage(
                        checkNotNull(predecessor),
                        downsample,
                        "content",
                        IntRect(IntOffset.Zero, outputSize),
                        linearSampling = true,
                    )
                if (index >= packedFirstLevel) skikoLevels[index] = result
                predecessor = result
            }
        }

        if (replay != null) {
            replayAtlas =
                replay.record(
                    checkNotNull(baseLayer),
                    context.density,
                    context.layoutDirection,
                    chain,
                    levelRects,
                    packedFirstLevel,
                    checkNotNull(replayFilters),
                    atlasSize,
                )
            return
        }

        val atlasLayer = atlas ?: createLayer().also { atlas = it }
        atlasLayer.compositingStrategy = CompositingStrategy.Auto
        atlasLayer.renderEffect = null
        atlasLayer.clip = false
        atlasLayer.topLeft = IntOffset.Zero
        atlasLayer.record(context.density, context.layoutDirection, atlasSize) {
            drawMatte()
            levelRects.forEachIndexed { index, (val bounds, val tileLevel = level) ->
                (val left, val top, val right, val bottom) = bounds
                val level = packedFirstLevel + index
                clipRect(
                    left.toFloat(),
                    top.toFloat(),
                    right.toFloat(),
                    bottom.toFloat(),
                ) {
                    val origin = tileLevel.topLeft + regions[level].topLeft
                    translate(origin.x.toFloat(), origin.y.toFloat()) {
                        if (nestedRenderEffectsMaterialize) {
                            drawLevel(level)
                        } else {
                            drawImage(skikoLevels.getValue(level))
                        }
                    }
                }
            }
        }
        if (nestedRenderEffectsMaterialize) {
            this.atlasLayer = atlasLayer
            atlasBitmap = null
        } else {
            this.atlasLayer = null
            atlasBitmap = runSynchronousSuspend { atlasLayer.toImageBitmap() }
        }
    }

    private fun retainedLevels(count: Int): List<GraphicsLayer> {
        while (levels.size < count - 1) levels += createLayer()
        while (levels.size > count - 1) releaseLayer(levels.removeAt(levels.lastIndex))
        return levels
    }

    private fun releaseLayers() {
        levels.forEach { layer ->
            layer.renderEffect = null
            releaseLayer(layer)
        }
        levels.clear()
        listOfNotNull(base, atlas).forEach { layer ->
            layer.renderEffect = null
            releaseLayer(layer)
        }
        base = null
        replayAtlas = null
        atlas = null
        atlasLayer = null
        atlasBitmap = null
        previousSource = null
        retainedSource = null
    }
}

/**
 * Reuse the gap beside the mip levels without growing the backing. The intermediate layer also
 * holds the input atlas, so its dimensions bound the output. One extra texel per side keeps
 * bilinear reconstruction inside the tile at the transition to full resolution.
 */
internal fun mipInteriorTile(packed: IntSize, matte: IntRect, interior: Size): IntRect? {
    val width = ceil(interior.width * .25f).toInt() + 2
    val height = ceil(interior.height * .25f).toInt() + 2
    if (width > packed.width || height > packed.height) return null
    return if (matte.left == 0) {
        if (packed.width + width > matte.right) null
        else IntRect(IntOffset(packed.width, 0), IntSize(width, height))
    } else {
        if (packed.height + height > matte.bottom) null
        else IntRect(IntOffset(0, packed.height), IntSize(width, height))
    }
}

/**
 * A continuous contour has solid coverage throughout [opaque]. Reuse this part of the
 * full-resolution mask for both textures, leaving two pixels for filtering and rounding. The
 * returned offsets are relative to the mask's top left, including its shadow padding.
 */
internal fun mipMatteSlot(
    opaque: Rect,
    output: IntRect,
    packed: IntSize,
    interior: IntSize,
): IntRect? {
    val (left, top, right, bottom) = opaque.intersect(output.toRect())
    val slotLeft = ceil(left).toInt() + 2
    val slotTop = ceil(top).toInt() + 2
    val width = packed.width + interior.width
    val height = max(packed.height, interior.height)
    if (slotLeft + width + 2 > right || slotTop + height + 2 > bottom) return null
    return IntRect(IntOffset(slotLeft - output.left, slotTop - output.top), IntSize(width, height))
}

private class MipOpticsRenderer(
    private val resources: PrimitiveResources,
    private val boundaryCache: BoundaryGeometryCache,
) : BackdropPrimitiveRenderer<MipOpticsPrimitive> {
    private data class RasterKey(
        val pyramid: BackdropMipPyramid,
        val build: Int,
        val storage: IntRect,
        val output: IntRect,
        val geometry: BoundaryGeometry,
        val primitive: MipOpticsPrimitive,
        val density: Float,
    )

    private val finishUniforms = GlassFinishUniforms()
    private val host = resources.primitiveRuntime as? HighlightRenderHost
    private val sdf = host?.let(::HighlightSdfPreparation)
    private var boundField: HighlightSdfField? = null
    private var boundPath: BoundaryGeometry? = null
    private var rasterKey: RasterKey? = null
    private var recordedMatte: RecordedMipMatte? = null
    private var matteKey: MipMatte? = null
    private var continuousField: RuntimeShader? = null
    private var shadowLayer: GraphicsLayer? = null
    private var interiorLayer: GraphicsLayer? = null
    private var output: GraphicsLayer? = null
    private var previousBelow: Boolean? = null
    private var shaderSignature: MipOpticsShaderSignature? = null
    private var currentShader: RuntimeShader? = null

    override fun prepare(primitive: MipOpticsPrimitive, context: BackdropPrimitiveContext) {
        val pool = resources.mipPyramids ?: return
        val span = primitive.levelSpan(context)
        if (span.last <= 0 && primitive.finish == null && primitive.scale == 1f) return
        val storage = context.inputBounds[0].pixelAligned().toIntRect()
        pool.reserve(primitive.pyramidKey(context as PrimitiveContext, storage), span)
    }

    override fun draw(
        scope: DrawScope,
        primitive: MipOpticsPrimitive,
        context: BackdropPrimitiveDrawContext,
    ) {
        val source = context.input(0)
        if (source.bounds.isEmpty) return
        val storage = source.bounds.pixelAligned().toIntRect()
        if (
            storage.width <= 0 ||
                storage.height <= 0 ||
                storage.width > 16384 ||
                storage.height > 16384
        )
            return
        val geometry =
            boundaryCache
                .resolve(
                    context.shape,
                    context.size,
                    context.layoutDirection,
                    context.density,
                )
                .geometry
        if (geometry.isEmpty) return
        val requestedSpan = primitive.levelSpan(context)
        val request = primitive.pyramidKey(context as PrimitiveContext, storage)
        val key = resources.mipPyramids?.samplingKey(request) ?: request
        val replayMatte = request.matte?.takeIf { key.matte == null }
        val pyramid =
            if (requestedSpan.last <= 0 && primitive.finish == null && primitive.scale == 1f) null
            else
                resources.mipPyramids?.acquire(
                    key,
                    source,
                    context,
                    storage,
                    requestedSpan,
                )
        val levelRects =
            pyramid?.levelRects
                ?: listOf(IntRect(IntOffset.Zero, storage.size).let { MipTile(it, it) })
        val firstLevel = pyramid?.firstLevel ?: 0
        val detached = key.matte?.takeIf { pyramid?.grid?.stack != null }
        val packed = pyramid?.packedSize() ?: storage.size
        val tile =
            replayMatte?.let { IntRect(IntOffset.Zero, it.output.size) }
                ?: detached?.place(packed, previousBelow)
                ?: pyramid?.matte?.place(levelRects.atlasSize())
        previousBelow = if (detached != null) tile?.left == 0 else null
        val atlasSize =
            if (tile == null) packed
            else IntSize(max(packed.width, tile.right), max(packed.height, tile.bottom))
        if (atlasSize.width > 16384 || atlasSize.height > 16384) return
        val levelCapacity = mipAtlasLevelCapacity(levelRects.size)
        val variant = primitive.finish?.let { finishUniforms.prepare(it, context, tile != null) }
        val resolution = primitive.resolution
        val edge = resolution.edgeOpacity > 0f && resolution.edgeHeight > 0f
        val clampOnly = primitive.edgeTreatment == TileMode.Clamp
        // Path topology only affects the field program. The material has a fixed sampler.
        val shared =
            variant != null &&
                variant.exclusions in 0..1 &&
                variant.diffuse &&
                variant.lights <= 4 &&
                variant.matte == !geometry.isAnalytic &&
                levelCapacity == 8 &&
                clampOnly &&
                !resolution.chromaticAberration &&
                !edge
        // Binding a merged field twice duplicates all of its uniform arrays on GLES.
        val dual =
            !geometry.isAnalytic &&
                (geometry.continuousBoundary != null ||
                    geometry.segmentCount <= PresetSegmentCapacity) &&
                variant?.diffuse == true &&
                variant.exclusions != null
        val signature =
            MipOpticsShaderSignature(
                replayMatte != null,
                dual,
                geometry.isAnalytic,
                levelCapacity,
                clampOnly,
                resolution.chromaticAberration,
                shared || resolution.hasSamplingEffects,
                edge,
                if (shared) GlassPrograms.finish(geometry.isAnalytic) else variant,
            )
        val shader =
            if (signature == shaderSignature) {
                checkNotNull(currentShader)
            } else {
                val key = "MipOptics.$signature"
                val next =
                    if (shared) {
                        resources.obtainRuntimeShader(
                            key,
                            when {
                                geometry.isAnalytic -> GlassPrograms.analytic
                                signature.separateMatte && dual -> GlassPrograms.replayPath
                                signature.separateMatte -> GlassPrograms.replaySinglePath
                                dual -> GlassPrograms.path
                                else -> GlassPrograms.singlePath
                            },
                        )
                    } else
                        resources.obtainRuntimeShader(
                            key,
                            mipOpticsShader(
                                analytic = geometry.isAnalytic,
                                levelCapacity = levelCapacity,
                                clampOnly = clampOnly,
                                chromaticAberration = resolution.chromaticAberration,
                                hasSamplingEffects = resolution.hasSamplingEffects,
                                edge = edge,
                                finish = variant,
                                dual = dual,
                                separateMatte = signature.separateMatte,
                            ),
                        )
                next.also {
                    boundPath = null
                    shaderSignature = signature
                    currentShader = it
                }
            }
        val atlasLayer = pyramid?.atlasLayer
        val atlasBitmap = pyramid?.atlasBitmap

        if (signature.finish != null)
            finishUniforms.bind(
                shader,
                checkNotNull(primitive.finish),
                signature.finish,
                context.density,
            )
        if (geometry.isAnalytic) {
            sdf?.reset()
            boundField = null
            geometry.configureShader(shader)
        } else {
            val field =
                if (sdf != null && host != null) {
                    val width =
                        with(context.density) { primitive.finish?.highlight?.width?.toPx() ?: 0f }
                    val size =
                        IntSize(ceil(context.size.width).toInt(), ceil(context.size.height).toInt())
                    val stroke = ceil(width * 0.5333333f + 2f).toInt()
                    val ring = ceil(width * 8f).toInt()
                    val area =
                        IntRect(-stroke, -stroke - ring, size.width + stroke, size.height + stroke)
                    sdf.field(
                        geometry,
                        context.size,
                        size,
                        0,
                        context.density.density,
                        context.density.fontScale,
                        context.layoutDirection,
                        0f,
                        host.precision().sdfResolutionDivisor,
                        false,
                        area,
                    )
                } else null
            if (geometry !== boundPath || field !== boundField) {
                val child =
                    if (field == null) buildMipPathField(geometry, resources::obtainRuntimeShader)
                    else
                        resources
                            .obtainRuntimeShader("MipCachedField", GlassPrograms.cachedField)
                            .also {
                                field.bind(it, 0, Offset.Zero, null)
                            }
                continuousField =
                    if (field == null && geometry.continuousBoundary != null) child else null
                shader.bindMipPathField("pathField", child)
                if (dual) shader.bindMipPathField("ringField", child)
                boundPath = geometry
                boundField = field
                rasterKey = null
            }
        }
        // A cached distance image may omit the shadow padding. Only the direct continuous
        // field is defined over the entire offset shadow kernel.
        val fieldCoverage =
            nestedRenderEffectsMaterialize &&
                shared &&
                detached != null &&
                geometry.continuousBoundary != null &&
                continuousField != null &&
                (detached.radius == null || detached.canReduceShadow)
        var interiorTile: IntRect? = null
        var matteSlot: IntRect? = null
        request.matte?.let {
            // Only a constant blur profile can omit the distance inside the certified region.
            (val left, val top, val right, val bottom) =
                if (
                    resolution.mainBlurAlpha0 == resolution.mainBlurAlpha1 &&
                        !resolution.chromaticAberration &&
                        !edge
                ) {
                    val highlight = primitive.finish?.highlight
                    val band =
                        with(context.density) {
                            if (highlight == null) 0f
                            else
                                highlight.width.toPx() *
                                    if (highlight.includeDiffuse) 26.15f else 1f
                        }
                    val margin =
                        maxOf(
                            resolution.innerHeight,
                            resolution.outerHeight,
                            band,
                            context.density.density,
                        )
                    geometry.contourFreeBounds.deflate(margin + 1f)
                } else Rect.Zero
            shader.setFloatUniform(
                "glassInterior",
                left,
                top,
                right,
                bottom,
            )
            checkNotNull(tile)
            shader.setFloatUniform("interiorTile", 0f, 0f, 0f)
            // The continuous shape certifies opaque coverage throughout this rectangle.
            // Keep moving lights at full resolution and reserve six pixels for the guard texels.
            if (
                nestedRenderEffectsMaterialize &&
                    detached != null &&
                    geometry.continuousBoundary != null &&
                    shared &&
                    variant.lights == 0 &&
                    primitive.scale <= .25f &&
                    primitive.blurRadius * resolution.mainBlurAlpha0 >= 8f &&
                    right - left >= 256f &&
                    bottom - top >= 256f &&
                    context.requestedBounds.contains(Offset(left - 6f, top - 6f)) &&
                    context.requestedBounds.contains(Offset(right + 6f, bottom + 6f))
            ) {
                val interior = mipInteriorTile(packed, tile, Size(right - left, bottom - top))
                if (interior != null) {
                    val slot =
                        if (!fieldCoverage) null
                        else
                            mipMatteSlot(
                                geometry.contourFreeBounds,
                                it.output,
                                packed,
                                interior.size,
                            )
                    matteSlot = slot
                    interiorTile =
                        if (slot == null) interior
                        else IntRect(IntOffset(slot.left + packed.width, slot.top), interior.size)
                }
            }
            val slot = matteSlot
            shader.setFloatUniform("fieldCoverage", if (fieldCoverage) 1f else 0f)
            val origin = if (slot == null) tile.topLeft else IntOffset.Zero
            shader.setFloatUniform(
                "matteOrigin",
                (origin.x - it.output.left).toFloat(),
                (origin.y - it.output.top).toFloat(),
            )
        }
        val visible = context.requestedBounds.pixelAligned().toIntRect()
        val position =
            if (nestedRenderEffectsMaterialize && pyramid != null) visible.topLeft
            else storage.topLeft
        shader.setFloatUniform("origin", -position.x.toFloat(), -position.y.toFloat())
        val sampleOffset = resources.mipPyramids?.sampleOffset(key) ?: Offset.Zero
        shader.setFloatUniform(
            "sourceOrigin",
            sampleOffset.x - storage.left,
            sampleOffset.y - storage.top,
        )
        shader.setFloatUniform(
            "outputRegion",
            visible.left.toFloat(),
            visible.top.toFloat(),
            visible.right.toFloat(),
            visible.bottom.toFloat(),
        )
        val baseSize = pyramid?.grid?.window?.size ?: storage.size
        shader.setFloatUniform("atlasBaseSize", baseSize.width.toFloat(), baseSize.height.toFloat())
        val sampledSize = baseSize.sampledSize(primitive.scale)
        val texels = pyramid?.grid?.texels()?.toTexels(baseSize, sampledSize)
        shader.setFloatUniform(
            "sourceTexels",
            texels?.left ?: 0f,
            texels?.top ?: 0f,
            texels?.right ?: sampledSize.width.toFloat(),
            texels?.bottom ?: sampledSize.height.toFloat(),
        )
        if (!signature.clampOnly)
            shader.setIntUniform("edgeTreatment", primitive.edgeTreatment.shaderValue)
        shader.setFloatUniform("atlasFirstLevel", firstLevel.toFloat())
        shader.setFloatUniform("atlasLastLevel", (levelRects.lastIndex).toFloat())
        fun bindLevels(offset: IntOffset) {
            for (index in 0 until levelCapacity) {
                val rect = levelRects.getOrNull(index)?.level
                if (rect == null) {
                    shader.setFloatUniform("atlasRect$index", 0f, 0f, 0f, 0f)
                } else {
                    shader.setFloatUniform(
                        "atlasRect$index",
                        (rect.left + offset.x).toFloat(),
                        (rect.top + offset.y).toFloat(),
                        rect.width.toFloat(),
                        rect.height.toFloat(),
                    )
                }
            }
        }
        bindLevels(IntOffset.Zero)
        shader.bindHighlightColorSpace()
        shader.setFloatUniform("pointScale", context.density.density)
        shader.setFloatUniform("lensCenter", context.size.width * .5f, context.size.height * .5f)
        shader.setFloatUniform("normalMix", resolution.normalMix)
        shader.setFloatUniform("depthEffect", if (resolution.depthEffect) 1f else 0f)
        shader.setFloatUniform("mainRadius", primitive.blurRadius * primitive.scale)
        shader.setFloatUniform(
            "mainBlurParameters",
            resolution.mainBlurDistance,
            resolution.mainBlurAlpha0,
            resolution.mainBlurAlpha1,
        )
        shader.setFloatUniform(
            "lensParameters",
            reciprocal(resolution.innerHeight),
            -resolution.innerAmount,
            reciprocal(resolution.outerHeight),
            resolution.outerAmount,
        )
        if (signature.hasSamplingEffects) {
            shader.setFloatUniform("outerOpacity", resolution.refractionOpacity)
        }
        if (resolution.chromaticAberration) {
            shader.setFloatUniform(
                "aberrationParameters",
                resolution.aberrationAmount,
                cos(resolution.aberrationAngle),
                sin(resolution.aberrationAngle),
            )
            shader.setFloatUniform(
                "aberrationInverseHeight",
                reciprocal(resolution.aberrationHeight),
            )
        }
        if (signature.hasSamplingEffects) {
            shader.setFloatUniform(
                "fillParameters",
                resolution.fillRadius * primitive.scale,
                resolution.lighten,
                resolution.darken,
                resolution.normal,
            )
        }
        if (resolution.edgeOpacity > 0f && resolution.edgeHeight > 0f) {
            shader.setFloatUniform(
                "edgeParameters",
                resolution.edgeHeight,
                resolution.edgeAmount,
                resolution.edgeRadius * primitive.scale,
                resolution.edgeOpacity,
            )
            shader.setFloatUniform("edgeDarken", if (resolution.edgeDarken) 1f else 0f)
            bindFace(shader, "edgeFace", resolution.edgeFace)
        }
        bindFace(shader, "face", primitive.face)

        val origin = Offset(-storage.left.toFloat(), -storage.top.toFloat())
        if (pyramid?.replay != null) {
            if (replayMatte != null) {
                if (matteKey != replayMatte) {
                    val maskTile = checkNotNull(tile)
                    val outline =
                        context.shape.createOutline(
                            context.size,
                            context.layoutDirection,
                            context.density,
                        )
                    recordedMatte =
                        pyramid.replay.recordMatte(
                            context.density,
                            context.layoutDirection,
                            maskTile.size,
                        ) {
                            replayMatte.draw(this, maskTile, outline, pyramid.replay)
                        }
                    matteKey = replayMatte
                }
                checkNotNull(recordedMatte).bind(shader)
            }
            val brush = ShaderBrush(checkNotNull(pyramid.replayAtlas).bind(shader))
            val bounds = context.requestedBounds
            with(scope) {
                translate(storage.left.toFloat(), storage.top.toFloat()) {
                    drawRect(brush, bounds.topLeft + origin, bounds.size)
                }
            }
            return
        }
        val outputLayer = output ?: resources.createGraphicsLayer().also { output = it }
        outputLayer.compositingStrategy = CompositingStrategy.Offscreen
        outputLayer.clip = false
        outputLayer.alpha = 1f
        outputLayer.blendMode = BlendMode.SrcOver
        val previousKey = rasterKey
        rasterKey = null
        if (pyramid != null && !nestedRenderEffectsMaterialize) {
            // The atlas is the sampler's domain. Only the primitive output needs shading.
            val output = visible
            if (output.width <= 0 || output.height <= 0) return
            val key =
                RasterKey(
                    pyramid,
                    pyramid.buildCount,
                    storage,
                    output,
                    geometry,
                    primitive,
                    context.density.density,
                )
            if (previousKey != key || (variant?.lights ?: 0) > 0) {
                val region = output.translate(-storage.topLeft)
                val finalBitmap =
                    renderRuntimeShaderImage(
                        checkNotNull(atlasBitmap),
                        shader,
                        "content",
                        region,
                        linearSampling = false,
                    )
                outputLayer.renderEffect = null
                outputLayer.topLeft = IntOffset.Zero
                outputLayer.record(context.density, context.layoutDirection, output.size) {
                    drawImage(finalBitmap)
                }
            }
            if ((variant?.lights ?: 0) == 0) rasterKey = key
            with(scope) {
                translate(output.left.toFloat(), output.top.toFloat()) { drawLayer(outputLayer) }
            }
            return
        } else if (pyramid != null) {
            // The atlas already contains the storage translation and every packed mip level. The
            // effect is rebuilt every frame because a retained effect does not observe later
            // uniform updates on its shader.
            val interior = interiorTile
            if (interior != null) {
                val layer =
                    interiorLayer ?: resources.createGraphicsLayer().also { interiorLayer = it }
                // Each effect snapshots the uniforms. Bake the interior first, then let the
                // full-resolution pass sample it alongside the original atlas and matte.
                shader.setFloatUniform("interiorTile", 0f, 0f, -1f)
                layer.renderEffect = createRuntimeShaderEffect(shader, "content")
                layer.record(context.density, context.layoutDirection, packed) {
                    drawLayer(checkNotNull(atlasLayer))
                }
                shader.setFloatUniform(
                    "interiorTile",
                    interior.left.toFloat(),
                    interior.top.toFloat(),
                    1f,
                )
            }
            val slot = matteSlot
            // Only the final pass sees the translated atlas. The interior effect above
            // captured the original level coordinates.
            if (slot != null) bindLevels(slot.topLeft)
            outputLayer.renderEffect = createRuntimeShaderEffect(shader, "content")
            outputLayer.topLeft = IntOffset.Zero
            val inputSize = if (slot == null) atlasSize else checkNotNull(tile).size
            val backing =
                IntSize(max(visible.width, inputSize.width), max(visible.height, inputSize.height))
            val shadow =
                if (fieldCoverage && detached.radius != null) {
                    val layer =
                        shadowLayer
                            ?: resources.createGraphicsLayer().also {
                                shadowLayer = it
                            }
                    detached.recordFieldShadow(
                        context,
                        layer,
                        checkNotNull(continuousField),
                        resources.obtainRuntimeShader("MipShadowField", GlassPrograms.shadowField),
                    )
                    layer
                } else null
            outputLayer.record(context.density, context.layoutDirection, backing) {
                if (shadow != null)
                    checkNotNull(detached).drawFieldShadow(this, shadow, checkNotNull(tile), slot)
                if (slot == null) drawLayer(checkNotNull(atlasLayer))
                else
                    translate(slot.left.toFloat(), slot.top.toFloat()) {
                        drawLayer(checkNotNull(atlasLayer))
                    }
                if (interior != null) {
                    translate(interior.left.toFloat(), interior.top.toFloat()) {
                        clipRect(0f, 0f, interior.width.toFloat(), interior.height.toFloat()) {
                            drawLayer(checkNotNull(interiorLayer))
                        }
                    }
                }
                if (!fieldCoverage)
                    detached?.draw(
                        this,
                        checkNotNull(tile),
                        context.shape.createOutline(
                            context.size,
                            context.layoutDirection,
                            context.density,
                        ),
                    )
            }
        } else {
            outputLayer.renderEffect = source.runtimeShaderEffect(shader, "content", origin)
            outputLayer.recordSurfaceLayer(
                density = context.density,
                layoutDirection = context.layoutDirection,
                surfaceSize = context.size,
                topLeft = IntOffset.Zero,
                storageSize = storage.size,
                translationX = -storage.left.toFloat(),
                translationY = -storage.top.toFloat(),
            ) {
                source.draw(this)
            }
        }
        with(scope) {
            translate(position.x.toFloat(), position.y.toFloat()) { drawLayer(outputLayer) }
        }
    }

    override fun refresh() = release()

    override fun release() {
        matteKey = null
        recordedMatte = null
        continuousField = null
        shadowLayer?.let(resources::releaseGraphicsLayer)
        shadowLayer = null
        interiorLayer?.let(resources::releaseGraphicsLayer)
        interiorLayer = null
        output?.let(resources::releaseGraphicsLayer)
        output = null
        previousBelow = null
        rasterKey = null
        sdf?.release()
        boundField = null
        boundPath = null
        shaderSignature = null
        currentShader = null
    }

    private fun bindFace(shader: RuntimeShader, prefix: String, face: BackdropFace) {
        shader.setFloatUniform(
            "${prefix}Parameters",
            face.saturation,
            face.black,
            face.white,
            face.luminanceRollOff,
        )
        shader.setColorUniform("${prefix}Fill", face.fill)
    }
}

private fun reciprocal(value: Float): Float = if (value > 0f) 1f / value else 0f

private val TileMode.shaderValue: Int
    get() =
        when (this) {
            TileMode.Clamp -> 0
            TileMode.Repeated -> 1
            TileMode.Mirror -> 2
            TileMode.Decal -> 3
            else -> 0
        }

internal fun mipMainBlurDistanceDp(minimumDimensionDp: Float): Float = -minimumDimensionDp * .5f

internal fun IntSize.sampledSize(scale: Float): IntSize =
    IntSize(
        ceil(width * scale).toInt().coerceAtLeast(1),
        ceil(height * scale).toInt().coerceAtLeast(1),
    )

private fun Rect.toTexels(storage: IntSize, sampled: IntSize): Rect {
    val x = sampled.width.toFloat() / storage.width
    val y = sampled.height.toFloat() / storage.height
    return Rect(left * x, top * y, right * x, bottom * y)
}

private fun mipLod(radius: Float): Float {
    val packed = max(radius, 0f) * 1.6f
    return max(log2(if (packed < 2f) 1f + packed * .5f else packed), 0f)
}

/** Sizes of source levels `0..lastLevel`; every level halves the previous one. */
private fun mipLevelSizes(base: IntSize, lastLevel: Int): List<IntSize> {
    val result = mutableListOf(base)
    var size = base
    repeat(lastLevel) {
        if (size.width <= 1 && size.height <= 1) return@repeat
        size = IntSize((size.width / 2).coerceAtLeast(1), (size.height / 2).coerceAtLeast(1))
        result += size
    }
    return result
}

private fun IntSize.toSize() = Size(width.toFloat(), height.toFloat())

private fun IntRect.toRect() =
    Rect(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())

private fun Rect.toIntRect() =
    IntRect(
        floor(left).toInt(),
        floor(top).toInt(),
        ceil(right).toInt(),
        ceil(bottom).toInt(),
    )

internal fun mipAtlasLevelCapacity(levelCount: Int): Int {
    require(levelCount in 1..16) { "mip atlas has $levelCount levels, exceeding 16" }
    return if (levelCount <= 8) 8 else 16
}
