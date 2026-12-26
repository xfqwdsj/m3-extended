package top.ltfan.m3x.backdrop.highlight

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import top.ltfan.m3x.backdrop.AngleProfile
import top.ltfan.m3x.backdrop.BackdropImageInput
import top.ltfan.m3x.backdrop.BackdropPrimitiveDrawContext
import top.ltfan.m3x.backdrop.BackdropRenderResources
import top.ltfan.m3x.backdrop.BuiltinShaderProgramCache
import top.ltfan.m3x.backdrop.PrimitiveResources
import top.ltfan.m3x.backdrop.RuntimeShader
import top.ltfan.m3x.backdrop.RuntimeShaderVariantCache
import top.ltfan.m3x.backdrop.internal.BoundaryGeometry
import top.ltfan.m3x.backdrop.internal.BoundaryGeometryCache
import top.ltfan.m3x.backdrop.internal.BoundaryGeometryProvider
import top.ltfan.m3x.backdrop.internal.BoundaryShaderKind
import top.ltfan.m3x.backdrop.internal.bindBoundary
import top.ltfan.m3x.backdrop.internal.clipOutline
import top.ltfan.m3x.backdrop.internal.createRuntimeShaderEffect
import top.ltfan.m3x.backdrop.internal.setRuntimeShader
import top.ltfan.m3x.backdrop.internal.shaderUniformCapacity
import top.ltfan.m3x.backdrop.isRuntimeShaderSupported
import top.ltfan.m3x.compose.shape.toPath
import top.ltfan.math.AngleArc

private data class ShaderSignature(
    val boundaryKind: BoundaryShaderKind,
    val usesSdf: Boolean,
    val certifiedNormalsOnly: Boolean,
    val segmentCapacity: Int,
    val segmentGroupSize: Int,
    val angleProfileCapacity: Int,
    val exclusionCount: Int,
    val lightCapacity: Int,
    val variableWidth: Boolean,
    val usesSdfValidityMask: Boolean,
    val smoothstepProfile: Boolean,
    val defaultProfileAbscissas: Boolean,
    val edgeSamples: Int,
    val interiorSamples: Int,
    val reflection: HighlightReflectionShader?,
)

private data class FixedBandShaderSignature(
    val boundaryKind: BoundaryShaderKind,
    val usesSdf: Boolean,
    val certifiedNormalsOnly: Boolean,
    val segmentCapacity: Int,
    val segmentGroupSize: Int,
    val exclusionCount: Int,
    val usesSdfValidityMask: Boolean,
    val fixedBand: FixedBandHighlightShader,
)

private data class KeyFillShaderSignature(
    val boundaryKind: BoundaryShaderKind,
    val usesSdf: Boolean,
    val certifiedNormalsOnly: Boolean,
    val segmentCapacity: Int,
    val segmentGroupSize: Int,
    val exclusionCount: Int,
    val usesSdfValidityMask: Boolean,
    val includeDiffuse: Boolean,
)

private val RegularKeyFillVibrantMatrix =
    floatArrayOf(
        1.1201999f,
        -0.1894f,
        -0.019f,
        0f,
        -0.0563f,
        0.98709995f,
        -0.0191f,
        0f,
        -0.0563f,
        -0.1893f,
        1.1574f,
        0f,
        0f,
        0f,
        0f,
        1f,
    )

private val ClearKeyFillVibrantMatrix =
    floatArrayOf(
        1.3191999f,
        -.0477999970f,
        -0.0047f,
        0f,
        -0.0142f,
        1.2856f,
        -.0047999998f,
        0f,
        -0.0142f,
        -0.047599997f,
        1.3284999f,
        0f,
        0f,
        0f,
        0f,
        1f,
    )

private val RegularKeyFillVibrantBias = floatArrayOf(0.1471f, 0.1471f, 0.1471f, 0f)

private val ClearKeyFillVibrantBias = floatArrayOf(0.19999999f, 0.19999999f, 0.19999999f, 0f)

/** Shades highlights into receiver-owned layers. */
internal class ContourHighlightRenderer(
    private val resources: BackdropRenderResources,
    boundaryProvider: BoundaryGeometryProvider? = null,
) {
    private var highlightLayer: GraphicsLayer? = null
    private val additionalLayers = mutableListOf<GraphicsLayer>()

    private val roughPrograms = BuiltinShaderProgramCache<Int>(8)
    private val bandPrograms = BuiltinShaderProgramCache<HighlightBandSource.Signature>(2)
    private val roughSources = mutableMapOf<Int, HighlightRoughSource>()
    private val bandSources = mutableMapOf<Int, HighlightBandSource>()
    private val tiles = HighlightTiles()
    private val primitiveResources = resources as? PrimitiveResources
    private val host = primitiveResources?.primitiveRuntime as? HighlightRenderHost
    private val sdf = host?.let(::HighlightSdfPreparation)
    private val boundaryGeometries = boundaryProvider ?: BoundaryGeometryCache()
    private var customBoundaryGeometries: BoundaryGeometryCache? = null
    private var shaderSignature: ShaderSignature? = null
    private var currentShader: RuntimeShader? = null
    private var clipPath: Path? = null
    private val runtimeShaderCache = RuntimeShaderVariantCache<ShaderSignature>()
    private val fixedBandShaderCache = RuntimeShaderVariantCache<FixedBandShaderSignature>()
    private val keyFillShaderCache = RuntimeShaderVariantCache<KeyFillShaderSignature>()
    private val fixedBandPaint by lazy { Paint() }
    private var keyFillSignature: KeyFillShaderSignature? = null
    private var currentKeyFillShader: RuntimeShader? = null

    fun draw(
        scope: DrawScope,
        highlight: Highlight,
        outline: Outline,
        context: BackdropPrimitiveDrawContext,
        destination: BackdropImageInput?,
        environment: BackdropImageInput?,
        alpha: Float,
    ) {
        with(scope) {
            when (highlight) {
                is Basic ->
                    drawBasic(
                        outline,
                        toHighlightPx(highlight.width),
                        highlight.opacity * alpha,
                        highlight.color,
                        highlight.colorGain,
                    )
                is FixedBand -> drawFixedBand(highlight, outline, context, environment, alpha)
                is KeyFill ->
                    drawKeyFill(highlight, outline, context, checkNotNull(destination), alpha)
                is Contour ->
                    drawContour(
                        highlight,
                        outline,
                        context,
                        checkNotNull(destination),
                        environment,
                        alpha,
                    )
                None -> refresh()
            }
        }
    }

    fun refresh() {
        sdf?.reset()
        releaseOutputLayers()
        trimEnvironmentSources(tileCount = 0, hasRoughness = false, hasLightBand = false)
    }

    private fun trimEnvironmentSources(
        tileCount: Int,
        hasRoughness: Boolean,
        hasLightBand: Boolean,
    ) {
        for (index in roughSources.keys.filter { it >= tileCount || !hasRoughness }) {
            roughSources.remove(index)?.close()
        }
        for (index in bandSources.keys.filter { it >= tileCount || !hasLightBand }) {
            bandSources.remove(index)?.close()
        }
    }

    fun release() {
        refresh()
        sdf?.release()
        roughPrograms.clear()
        bandPrograms.clear()
        runtimeShaderCache.clear()
        fixedBandShaderCache.clear()
        keyFillShaderCache.clear()
        shaderSignature = null
        currentShader = null
        keyFillSignature = null
        currentKeyFillShader = null
        clipPath = null
    }

    private fun precision(): HighlightPrecision =
        host?.precision?.invoke()
            ?: primitiveResources?.highlightPrecision
            ?: HighlightPrecision.Default

    private fun boundaryGeometry(
        context: BackdropPrimitiveDrawContext,
        precision: HighlightPrecision,
    ): BoundaryGeometry {
        return if (precision.contourFlatness == HighlightFlatness) {
            customBoundaryGeometries = null
            boundaryGeometries.geometry(
                context.shape,
                context.size,
                context.layoutDirection,
                context.density,
            )
        } else {
            val cache =
                customBoundaryGeometries
                    ?: BoundaryGeometryCache().also { customBoundaryGeometries = it }
            cache
                .resolve(
                    context.shape,
                    context.size,
                    context.layoutDirection,
                    context.density,
                    precision.contourFlatness,
                )
                .geometry
        }
    }

    private fun DrawScope.drawFixedBand(
        highlight: Highlight.FixedBand,
        outline: Outline,
        context: BackdropPrimitiveDrawContext,
        environment: BackdropImageInput?,
        alpha: Float,
    ) {
        val width = toHighlightPx(highlight.width)
        val opacity = highlight.opacity * alpha
        val source = environment?.takeIf { highlight.environmentEnabled && !it.bounds.isEmpty }
        val maximumBandWidth = width * (highlight.widthProfile?.maximumResponse ?: 1f)
        if (
            opacity == 0f ||
                maximumBandWidth == 0f ||
                highlight.disabledNormalAngles.any(AngleArc::isFull) ||
                (source == null &&
                    (highlight.colorGain == 0f ||
                        highlight.color.alpha == 0f ||
                        highlight.strengthProfile?.maximumResponse == 0f))
        ) {
            refresh()
            return
        }
        require(maximumBandWidth.isFinite()) {
            "Profile-scaled highlight width must remain finite in pixels"
        }
        if (!isRuntimeShaderSupported()) {
            drawBasic(
                outline,
                maximumBandWidth,
                opacity,
                highlight.color,
                highlight.colorGain,
                BlendMode.SrcOver,
            )
            return
        }
        trimEnvironmentSources(tileCount = 0, hasRoughness = false, hasLightBand = false)
        val precision = precision()
        val geometry = boundaryGeometry(context, precision)
        if (geometry.isEmpty) {
            refresh()
            return
        }
        val safeSize = IntSize(ceil(size.width).toInt(), ceil(size.height).toInt())
        val contourFreeBounds = if (geometry.isAnalytic) Rect.Zero else geometry.contourFreeBounds
        tiles.prepare(
            safeSize,
            HighlightCompactSingleTilePixelBudget,
            contourFreeBounds,
            maximumBandWidth,
        )
        val field =
            sdf?.field(
                geometry,
                size,
                safeSize,
                HighlightCompactSingleTilePixelBudget,
                density,
                fontScale,
                layoutDirection,
                maximumBandWidth,
                precision.sdfResolutionDivisor,
                highlight.widthProfile?.isConstant != true,
            )
        val capacity = shaderUniformCapacity(geometry.segmentCount)
        val groupSize = geometry.segmentGroupSize(capacity)
        val kind = geometry.shaderKind(groupSize)
        val signature =
            FixedBandShaderSignature(
                boundaryKind = kind,
                usesSdf = field != null,
                certifiedNormalsOnly =
                    field == null &&
                        kind == BoundaryShaderKind.Segments &&
                        geometry.certifiesNormalsFor(size),
                segmentCapacity =
                    if (field == null && kind != BoundaryShaderKind.Analytic) capacity else 0,
                segmentGroupSize =
                    if (field == null && kind == BoundaryShaderKind.Segments) groupSize else 0,
                exclusionCount = highlight.disabledNormalAngles.size,
                usesSdfValidityMask = field?.usesValidityMask == true,
                fixedBand =
                    FixedBandHighlightShader(
                        highlight.widthProfile?.capacity,
                        highlight.strengthProfile?.capacity,
                        source != null,
                    ),
            )
        val shader =
            fixedBandShaderCache.obtain(signature) {
                fixedBandHighlightTileShader(
                    geometry,
                    signature.segmentCapacity,
                    signature.segmentGroupSize,
                    signature.certifiedNormalsOnly,
                    signature.usesSdf,
                    signature.usesSdfValidityMask,
                    signature.exclusionCount,
                    signature.fixedBand,
                )
            }
        if (field == null)
            geometry.bindBoundary(shader, signature.segmentCapacity, signature.segmentGroupSize)
        shader.setFloatUniform("tileBounds", 0f, 0f, size.width, size.height)
        shader.setFloatUniform("width", width)
        shader.setFloatUniform("maximumBandWidth", maximumBandWidth)
        shader.setFloatUniform("colorGain", highlight.colorGain)
        shader.setColorUniform("fixedColor", highlight.color)
        if (source != null) shader.setFloatUniform("environmentGain", highlight.environmentGain)
        if (highlight.widthProfile == null || highlight.strengthProfile == null) {
            val angle = highlight.lightAngle.normalized().radians.toFloat()
            shader.setFloatUniform("directionVector", cos(angle), sin(angle))
        }
        highlight.widthProfile?.let { uploadAngleProfileUniforms(shader, it, "Width") }
        highlight.strengthProfile?.let { uploadAngleProfileUniforms(shader, it, "Strength") }
        if (signature.exclusionCount > 0)
            shader.setFloatUniform("exclusions", highlight.exclusionUniforms)

        val recordingDensity = Density(density, fontScale)
        val roundedClipPath =
            if (outline is Outline.Rounded) clipPath ?: Path().also { clipPath = it } else null
        val tileCount = field?.layout?.tiles?.size ?: tiles.count
        trimOutputLayers(tileCount)
        val canvas = drawContext.canvas
        canvas.save()
        try {
            canvas.clipOutline(outline, roundedClipPath)
            for (index in 0 until tileCount) {
                val output = field?.layout?.tiles?.get(index)?.output ?: tiles[index]
                val storage =
                    IntRect(
                        maxOf(0, output.left - HighlightTileNeighborPadding),
                        maxOf(0, output.top - HighlightTileNeighborPadding),
                        minOf(safeSize.width, output.right + HighlightTileNeighborPadding),
                        minOf(safeSize.height, output.bottom + HighlightTileNeighborPadding),
                    )
                val origin = Offset(-storage.left.toFloat(), -storage.top.toFloat())
                shader.setFloatUniform("origin", origin.x, origin.y)
                val layer = outputLayer(index)
                layer.alpha = opacity
                layer.blendMode = SrcOver
                val layerBounds = Rect(Offset.Zero, storage.size.toSize())
                val effect =
                    field?.bind(shader, index, origin, layerBounds.takeIf { source != null })
                        ?: source?.let {
                            createRuntimeShaderEffect(shader, "destination", layerBounds)
                        }
                layer.renderEffect = effect
                if (effect == null) fixedBandPaint.setRuntimeShader(shader)
                layer.record(recordingDensity, layoutDirection, storage.size) {
                    when {
                        source != null -> translate(origin.x, origin.y) { source.draw(this) }
                        effect != null -> drawRect(Color.Transparent)
                        else -> drawContext.canvas.drawRect(layerBounds, fixedBandPaint)
                    }
                }
                canvas.save()
                try {
                    canvas.clipRect(output.floatBounds())
                    canvas.translate(storage.left.toFloat(), storage.top.toFloat())
                    drawLayer(layer)
                } finally {
                    canvas.restore()
                }
            }
        } finally {
            canvas.restore()
        }
    }

    private fun DrawScope.drawContour(
        highlight: Highlight.Contour,
        outline: Outline,
        context: BackdropPrimitiveDrawContext,
        destination: BackdropImageInput,
        environment: BackdropImageInput?,
        alpha: Float,
    ) {
        val width = toHighlightPx(highlight.width)
        val height = toHighlightPx(highlight.height)
        val environmentBounds = environment?.bounds?.takeUnless(Rect::isEmpty)
        val reflection = if (environmentBounds == null) null else highlight.reflectionRequest()
        val maximumWidthResponse = highlight.maximumWidthResponse
        if (
            highlight.opacity <= 0f ||
                alpha <= 0f ||
                width == 0f ||
                height == 0f ||
                maximumWidthResponse == 0f ||
                highlight.maximumLuminanceGain == 0f ||
                (reflection == null &&
                    (highlight.lights.isEmpty() ||
                        (highlight.diffuseGain == 0f && highlight.specularGain == 0f))) ||
                highlight.disabledNormalAngles.any { it.isFull }
        ) {
            refresh()
            return
        }
        val maximumBandWidth = width * maximumWidthResponse
        require(maximumBandWidth.isFinite()) {
            "profile-scaled highlight width must remain finite in pixels"
        }
        if (!isRuntimeShaderSupported()) {
            highlight.lights
                .maxByOrNull { it.color.alpha }
                ?.let { light ->
                    drawBasic(outline, maximumBandWidth, highlight.opacity * alpha, light.color, 1f)
                }
            return
        }
        val precision = precision()
        val geometry = boundaryGeometry(context, precision)
        if (geometry.isEmpty) {
            refresh()
            return
        }
        val reflectionDistance = reflection?.let { toHighlightPx(it.distance) } ?: 0f
        val contourColorSpread = reflection?.let { toHighlightPx(it.contourColorSpread) } ?: 0f
        val roughnessRadius = reflection?.roughnessRadius(density) ?: 0f
        val hasLightBand = reflection?.mode == ParallelLightBand
        val hasRoughness = reflection != null && (roughnessRadius > 0f || hasLightBand)
        val reflectionSupport = reflection?.samplingSupport(density) ?: 0f
        val safeSize = IntSize(ceil(size.width).toInt(), ceil(size.height).toInt())
        val singleTilePixelBudget =
            if (hasLightBand) HighlightCompactSingleTilePixelBudget
            else HighlightContourSingleTilePixelBudget
        tiles.prepare(
            safeSize,
            singleTilePixelBudget,
            geometry.contourFreeBounds,
            maximumBandWidth,
        )
        val field =
            sdf?.field(
                geometry,
                size,
                safeSize,
                singleTilePixelBudget,
                density,
                fontScale,
                layoutDirection,
                maximumBandWidth,
                precision.sdfResolutionDivisor,
                highlight.hasVariableWidth,
            )

        val profileControls = (highlight.profile as? Curve)?.controls
        val angleProfileCapacity = highlight.widthProfile.capacity
        val segmentCapacity = shaderUniformCapacity(geometry.segmentCount)
        val segmentGroupSize = geometry.segmentGroupSize(segmentCapacity)
        val lightCapacity = shaderUniformCapacity(maxOf(1, highlight.lights.size))
        val boundaryKind = geometry.shaderKind(segmentGroupSize)
        val signature =
            ShaderSignature(
                boundaryKind = boundaryKind,
                usesSdf = field != null,
                certifiedNormalsOnly =
                    field == null && boundaryKind == Segments && geometry.certifiesNormalsFor(size),
                segmentCapacity = if (boundaryKind == Analytic) 0 else segmentCapacity,
                segmentGroupSize = if (boundaryKind == Segments) segmentGroupSize else 0,
                angleProfileCapacity = angleProfileCapacity,
                exclusionCount = highlight.disabledNormalAngles.size,
                lightCapacity = lightCapacity,
                variableWidth = highlight.hasVariableWidth,
                usesSdfValidityMask = field?.usesValidityMask == true,
                smoothstepProfile = highlight.profile.isSmoothstep,
                defaultProfileAbscissas =
                    profileControls != null &&
                        profileControls[0] == DefaultProfileX1 &&
                        profileControls[2] == DefaultProfileX2,
                edgeSamples = precision.edgeSamples,
                interiorSamples = precision.interiorSamples,
                reflection =
                    if (reflection != null && environmentBounds != null) {
                        val samples =
                            if (reflection.mode == Plane && highlight.sampling == Projected) {
                                val span =
                                    minOf(
                                        2f * reflectionDistance + 2f,
                                        maxOf(environmentBounds.width, environmentBounds.height) +
                                            4f,
                                    )
                                shaderUniformCapacity(ceil(span + 3f).toInt().coerceIn(32, 4096))
                            } else 0
                        HighlightReflectionShader(
                            reflection.mode,
                            samples,
                            contourColorSpread > 0f,
                            profileControls == null ||
                                (profileControls[0] <= profileControls[2] &&
                                    profileControls[1] >= 0f &&
                                    profileControls[1] <= profileControls[3] &&
                                    profileControls[3] <= 1f),
                        )
                    } else null,
            )
        val shader =
            if (shaderSignature == signature) {
                checkNotNull(currentShader)
            } else {
                runtimeShaderCache
                    .obtain(signature) {
                        physicalHighlightTileShader(
                            boundary = geometry,
                            segmentCapacity = signature.segmentCapacity,
                            segmentGroupSize = signature.segmentGroupSize,
                            certifiedNormalsOnly = signature.certifiedNormalsOnly,
                            hasDestination = true,
                            angleProfileCapacity = signature.angleProfileCapacity,
                            exclusionCount = signature.exclusionCount,
                            lightCapacity = signature.lightCapacity,
                            variableWidth = signature.variableWidth,
                            useSdf = signature.usesSdf,
                            usesSdfValidityMask = signature.usesSdfValidityMask,
                            smoothstepProfile = signature.smoothstepProfile,
                            edgeSamples = signature.edgeSamples,
                            interiorSamples = signature.interiorSamples,
                            reflection = signature.reflection,
                            defaultProfileAbscissas = signature.defaultProfileAbscissas,
                        )
                    }
                    .also {
                        currentShader = it
                        shaderSignature = signature
                    }
            }

        // SDF supplies distance and normals; the contour still determines exact containment.
        geometry.bindBoundary(shader, signature.segmentCapacity, signature.segmentGroupSize)
        shader.setFloatUniform("tileBounds", 0f, 0f, size.width, size.height)
        shader.setFloatUniform("width", width)
        shader.setFloatUniform("height", height)
        shader.setFloatUniform("maximumBandWidth", maximumBandWidth)
        shader.setFloatUniform("diffuseGain", highlight.diffuseGain)
        shader.bindHighlightLuminance(highlight.maximumLuminanceGain)
        shader.setFloatUniform("highlightOpacity", highlight.opacity * alpha)
        if (signature.reflection == null) {
            shader.bindBevelSpecular(highlight.roughness, highlight.specularGain)
        } else {
            shader.setFloatUniform("roughness", highlight.roughness)
            shader.setFloatUniform("specularGain", highlight.specularGain)
            shader.setFloatUniform("reflectionDistance", reflectionDistance)
            shader.setFloatUniform("environmentGain", highlight.environmentGain)
            shader.setFloatUniform("reflectionTint", highlight.reflectionTint)
            shader.setFloatUniform(
                "edgeBounds",
                geometry.bounds.left,
                geometry.bounds.top,
                geometry.bounds.right,
                geometry.bounds.bottom,
            )
            if (signature.reflection.hasContourColorSpread) {
                shader.setFloatUniform("contourColorSpread", contourColorSpread)
            }
        }
        if (signature.exclusionCount > 0) {
            shader.setFloatUniform("exclusions", highlight.exclusionUniforms)
        }
        if (!highlight.profile.isSmoothstep) {
            shader.setFloatUniform("profileCurve", (highlight.profile as Curve).controls)
        }
        uploadAngleProfileUniforms(shader, highlight.widthProfile)
        uploadLightUniforms(shader, highlight.lights, lightCapacity)

        val recordingDensity = Density(density, fontScale)
        val roundedClipPath =
            if (outline is Rounded) clipPath ?: Path().also { clipPath = it } else null
        val tileCount = field?.layout?.tiles?.size ?: tiles.count
        trimOutputLayers(tileCount)
        trimEnvironmentSources(tileCount, hasRoughness, hasLightBand)
        val canvas = drawContext.canvas
        canvas.save()
        try {
            canvas.clipOutline(outline, roundedClipPath)
            for (index in 0 until tileCount) {
                (val left, val top, val right, val bottom) =
                    field?.layout?.tiles?.get(index)?.output ?: tiles[index]
                // Fractional transforms sample adjacent pixels across the disjoint output tiles.
                val storage =
                    IntRect(
                        maxOf(0, left - HighlightTileNeighborPadding),
                        maxOf(0, top - HighlightTileNeighborPadding),
                        minOf(safeSize.width, right + HighlightTileNeighborPadding),
                        minOf(safeSize.height, bottom + HighlightTileNeighborPadding),
                    )
                val required =
                    if (reflection != null && environmentBounds != null) {
                        storage
                            .floatBounds()
                            .inflate(reflectionSupport)
                            .intersect(environmentBounds)
                    } else Zero
                val sourceStorage =
                    if (!hasLightBand) required
                    else if (required.isEmpty) storage.floatBounds()
                    else
                        Rect(
                            minOf(required.left, storage.left.toFloat()),
                            minOf(required.top, storage.top.toFloat()),
                            maxOf(required.right, storage.right.toFloat()),
                            maxOf(required.bottom, storage.bottom.toFloat()),
                        )
                val roughSource =
                    if (hasRoughness && !sourceStorage.isEmpty) {
                        roughSources
                            .getOrPut(index) { HighlightRoughSource(resources, roughPrograms) }
                            .also {
                                it.record(
                                    this,
                                    checkNotNull(environment),
                                    outline,
                                    sourceStorage,
                                    roughnessRadius,
                                )
                            }
                    } else null
                // Band texels are read only within maximumBandWidth + 0.75 pixels of the contour.
                val exactFullSurfaceTile = field == null && tileCount == 1
                val maximumSampleDistance =
                    if (exactFullSurfaceTile) maximumBandWidth + 1.5f else null
                val bandSource =
                    if (hasLightBand) {
                        bandSources
                            .getOrPut(index) { HighlightBandSource(resources, bandPrograms) }
                            .also {
                                it.record(
                                    this,
                                    checkNotNull(environment),
                                    geometry,
                                    sourceStorage,
                                    storage.floatBounds(),
                                    maximumSampleDistance,
                                    reflectionDistance,
                                    checkNotNull(roughSource),
                                    highlight.roughness,
                                )
                            }
                    } else null
                val atlas =
                    if (reflection == null) null
                    else
                        HighlightInputAtlas(
                            storage,
                            if (bandSource == null) required else storage.floatBounds(),
                        )
                val origin = Offset(-storage.left.toFloat(), -storage.top.toFloat())
                shader.setFloatUniform("origin", origin.x, origin.y)
                if (atlas != null) {
                    (val left, val top, val right, val bottom) = atlas.reflectionBounds
                    shader.setFloatUniform(
                        "reflectionOrigin",
                        atlas.reflectionOrigin.x,
                        atlas.reflectionOrigin.y,
                    )
                    shader.setFloatUniform(
                        "reflectionBounds",
                        left,
                        top,
                        right,
                        bottom,
                    )
                }
                val layer = outputLayer(index)
                layer.alpha = 1f
                layer.blendMode = Src
                val layerSize = atlas?.size ?: storage.size
                val layerBounds = Rect(Offset.Zero, layerSize.toSize())
                layer.renderEffect =
                    field?.bind(shader, index, origin, layerBounds)
                        ?: createRuntimeShaderEffect(shader, "destination", layerBounds)
                layer.record(recordingDensity, layoutDirection, layerSize) {
                    if (atlas == null) {
                        translate(origin.x, origin.y) { destination.draw(this) }
                    } else {
                        clipRect(
                            right = storage.width.toFloat(),
                            bottom = storage.height.toFloat(),
                        ) {
                            translate(origin.x, origin.y) { destination.draw(this) }
                        }
                    }
                    if (atlas != null && !atlas.reflectionBounds.isEmpty) {
                        (val left, val top, val right, val bottom) = atlas.reflectionBounds
                        clipRect(left, top, right, bottom) {
                            translate(atlas.reflectionOrigin.x, atlas.reflectionOrigin.y) {
                                when {
                                    bandSource != null -> bandSource.draw(this)
                                    roughSource != null -> roughSource.draw(this)
                                    else -> checkNotNull(environment).draw(this)
                                }
                            }
                        }
                    }
                }
                canvas.save()
                try {
                    canvas.clipRect(
                        left.toFloat(),
                        top.toFloat(),
                        right.toFloat(),
                        bottom.toFloat(),
                    )
                    canvas.translate(storage.left.toFloat(), storage.top.toFloat())
                    drawLayer(layer)
                } finally {
                    canvas.restore()
                }
            }
        } finally {
            canvas.restore()
        }
    }

    private fun DrawScope.drawKeyFill(
        highlight: Highlight.KeyFill,
        outline: Outline,
        context: BackdropPrimitiveDrawContext,
        destination: BackdropImageInput,
        alpha: Float,
    ) {
        val width = toHighlightPx(highlight.width)
        val maximumBandWidth = width * if (highlight.includeDiffuse) 8f else 1f
        if (
            highlight.opacity <= 0f ||
                alpha <= 0f ||
                maximumBandWidth == 0f ||
                highlight.disabledNormalAngles.any(AngleArc::isFull)
        ) {
            refresh()
            return
        }
        if (!isRuntimeShaderSupported()) {
            drawBasic(outline, width, highlight.opacity * alpha, highlight.color, 1f)
            return
        }
        val precision = precision()
        val geometry = boundaryGeometry(context, precision)
        if (geometry.isEmpty) {
            refresh()
            return
        }
        val safeSize = IntSize(ceil(size.width).toInt(), ceil(size.height).toInt())
        tiles.prepare(
            safeSize,
            HighlightContourSingleTilePixelBudget,
            geometry.contourFreeBounds,
            maximumBandWidth,
        )
        val field =
            sdf?.field(
                geometry,
                size,
                safeSize,
                HighlightContourSingleTilePixelBudget,
                density,
                fontScale,
                layoutDirection,
                maximumBandWidth,
                precision.sdfResolutionDivisor,
                variableWidth = false,
            )
        val segmentCapacity = shaderUniformCapacity(geometry.segmentCount)
        val segmentGroupSize = geometry.segmentGroupSize(segmentCapacity)
        val boundaryKind = geometry.shaderKind(segmentGroupSize)
        val signature =
            KeyFillShaderSignature(
                boundaryKind = boundaryKind,
                usesSdf = field != null,
                certifiedNormalsOnly =
                    field == null && boundaryKind == Segments && geometry.certifiesNormalsFor(size),
                segmentCapacity = if (boundaryKind == Analytic) 0 else segmentCapacity,
                segmentGroupSize = if (boundaryKind == Segments) segmentGroupSize else 0,
                exclusionCount = highlight.disabledNormalAngles.size,
                usesSdfValidityMask = field?.usesValidityMask == true,
                includeDiffuse = highlight.includeDiffuse,
            )
        val shader =
            if (keyFillSignature == signature) {
                checkNotNull(currentKeyFillShader)
            } else {
                keyFillShaderCache
                    .obtain(signature) {
                        keyFillHighlightTileShader(
                            boundary = geometry,
                            segmentCapacity = signature.segmentCapacity,
                            segmentGroupSize = signature.segmentGroupSize,
                            certifiedNormalsOnly = signature.certifiedNormalsOnly,
                            useSdf = signature.usesSdf,
                            usesSdfValidityMask = signature.usesSdfValidityMask,
                            exclusionCount = signature.exclusionCount,
                            includeDiffuse = signature.includeDiffuse,
                        )
                    }
                    .also {
                        currentKeyFillShader = it
                        keyFillSignature = signature
                    }
            }
        geometry.bindBoundary(shader, signature.segmentCapacity, signature.segmentGroupSize)
        shader.setFloatUniform("tileBounds", 0f, 0f, size.width, size.height)
        shader.bindHighlightColorSpace()
        shader.bindKeyFill(highlight, width, alpha)

        val recordingDensity = Density(density, fontScale)
        val roundedClipPath =
            if (outline is Rounded) clipPath ?: Path().also { clipPath = it } else null
        val tileCount = field?.layout?.tiles?.size ?: tiles.count
        trimOutputLayers(tileCount)
        trimEnvironmentSources(tileCount, hasRoughness = false, hasLightBand = false)
        val canvas = drawContext.canvas
        canvas.save()
        try {
            canvas.clipOutline(outline, roundedClipPath)
            for (index in 0 until tileCount) {
                (val left, val top, val right, val bottom) =
                    field?.layout?.tiles?.get(index)?.output ?: tiles[index]
                val storage =
                    IntRect(
                        maxOf(0, left - HighlightTileNeighborPadding),
                        maxOf(0, top - HighlightTileNeighborPadding),
                        minOf(safeSize.width, right + HighlightTileNeighborPadding),
                        minOf(safeSize.height, bottom + HighlightTileNeighborPadding),
                    )
                val origin = Offset(-storage.left.toFloat(), -storage.top.toFloat())
                shader.setFloatUniform("origin", origin.x, origin.y)
                val layer = outputLayer(index)
                layer.alpha = 1f
                layer.blendMode = Src
                val layerBounds = Rect(Offset.Zero, storage.size.toSize())
                layer.renderEffect =
                    field?.bind(shader, index, origin, layerBounds)
                        ?: createRuntimeShaderEffect(shader, "destination", layerBounds)
                layer.record(recordingDensity, layoutDirection, storage.size) {
                    translate(origin.x, origin.y) { destination.draw(this) }
                }
                canvas.save()
                try {
                    canvas.clipRect(
                        left.toFloat(),
                        top.toFloat(),
                        right.toFloat(),
                        bottom.toFloat(),
                    )
                    canvas.translate(storage.left.toFloat(), storage.top.toFloat())
                    drawLayer(layer)
                } finally {
                    canvas.restore()
                }
            }
        } finally {
            canvas.restore()
        }
    }

    private fun uploadAngleProfileUniforms(
        shader: RuntimeShader,
        profile: AngleProfile,
        suffix: String = "",
    ) {
        if (profile.isConstant) {
            shader.setFloatUniform(
                if (suffix.isEmpty()) "constantWidthResponse" else "constant$suffix",
                profile.constantResponse,
            )
        } else {
            profile.upload(shader, suffix)
        }
    }

    private fun uploadLightUniforms(
        shader: RuntimeShader,
        lights: List<HighlightLight>,
        capacity: Int,
    ) {
        val directions = FloatArray(capacity * 2)
        val colors = FloatArray(capacity * 4)
        lights.forEachIndexed { index, (val sourceAngle, val sourceColor = color) ->
            if (index >= capacity) return@forEachIndexed
            val radians = sourceAngle.normalized().radians.toFloat()
            directions[index * 2] = -cos(radians)
            directions[index * 2 + 1] = -sin(radians)
            val offset = index * 4
            val color = sourceColor.convert(ColorSpaces.LinearExtendedSrgb)
            colors[offset] = color.red
            colors[offset + 1] = color.green
            colors[offset + 2] = color.blue
            colors[offset + 3] = color.alpha
        }
        shader.setIntUniform("activeLightCount", minOf(lights.size, capacity))
        shader.setFloatUniform("lightDirections", directions)
        shader.setFloatUniform("lightColors", colors)
    }

    private fun DrawScope.drawBasic(
        outline: Outline,
        width: Float,
        opacity: Float,
        color: Color,
        gain: Float,
        blendMode: BlendMode = BlendMode.Lighten,
    ) {
        refresh()
        if (width <= 0f || gain <= 0f) return
        val amount = minOf(1f, color.alpha * gain * opacity)
        if (amount <= 0f) return
        val path = outline.toPath()
        val canvas = drawContext.canvas
        canvas.save()
        try {
            canvas.clipOutline(outline, clipPath ?: Path().also { clipPath = it })
            drawPath(
                path,
                color.copy(alpha = amount),
                style = Stroke(width = width * 2f, cap = Round, join = Round),
                blendMode = blendMode,
            )
        } finally {
            canvas.restore()
        }
    }

    private fun outputLayer(index: Int): GraphicsLayer {
        if (index == 0)
            return highlightLayer ?: resources.createGraphicsLayer().also { highlightLayer = it }
        while (additionalLayers.size < index) additionalLayers += resources.createGraphicsLayer()
        return additionalLayers[index - 1]
    }

    private fun trimOutputLayers(count: Int) {
        while (additionalLayers.size > maxOf(0, count - 1)) {
            additionalLayers.removeAt(additionalLayers.lastIndex).let {
                it.renderEffect = null
                resources.releaseGraphicsLayer(it)
            }
        }
        if (count > 0) return
        highlightLayer?.let {
            it.renderEffect = null
            resources.releaseGraphicsLayer(it)
        }
        highlightLayer = null
    }

    private fun releaseOutputLayers() = trimOutputLayers(0)
}

private fun IntSize.toSize(): Size = Size(width.toFloat(), height.toFloat())

private fun DrawScope.toHighlightPx(width: Dp): Float =
    width.toPx().also {
        require(it.isFinite() && it >= 0f) {
            "highlight distance must remain finite and non-negative in pixels"
        }
    }

private fun IntRect.floatBounds(): Rect =
    Rect(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())

/** Keeps the destination and the active environment image in disjoint atlas regions. */
private class HighlightInputAtlas(output: IntRect, required: Rect) {
    val size: IntSize
    val reflectionOrigin: Offset
    val reflectionBounds: Rect

    init {
        if (required.isEmpty) {
            size = IntSize(output.width, output.height)
            reflectionOrigin = Offset.Zero
            reflectionBounds = Rect.Zero
        } else {
            val left = floor(required.left)
            val top = floor(required.top)
            val width = ceil(required.right).toInt() - left.toInt()
            val height = ceil(required.bottom).toInt() - top.toInt()
            val sideBySide =
                maxOf(output.width + width + 2, output.height, height) <
                    maxOf(output.width, width, output.height + height + 2)
            val x = if (sideBySide) output.width + 2 else 0
            val y = if (sideBySide) 0 else output.height + 2
            size = IntSize(maxOf(output.width, x + width), maxOf(output.height, y + height))
            reflectionOrigin = Offset(x - left, y - top)
            reflectionBounds = required.translate(reflectionOrigin)
        }
    }
}

internal fun RuntimeShader.bindKeyFill(highlight: Highlight.KeyFill, width: Float, alpha: Float) {
    val maximumBandWidth = width * if (highlight.includeDiffuse) 8f else 1f
    setFloatUniform("maximumBandWidth", maximumBandWidth)
    setFloatUniform("height", width)
    setFloatUniform("curvature", .75f)
    setFloatUniform("opacity", highlight.opacity * alpha)
    setColorUniform("highlightColor", highlight.color)
    val radians = highlight.angle.normalized().radians.toFloat()
    setFloatUniform("direction", -cos(radians), -sin(radians))
    if (highlight.disabledNormalAngles.isNotEmpty()) {
        setFloatUniform("exclusions", highlight.exclusionUniforms)
    }
    val matrix = if (highlight.clear) ClearKeyFillVibrantMatrix else RegularKeyFillVibrantMatrix
    val bias = if (highlight.clear) ClearKeyFillVibrantBias else RegularKeyFillVibrantBias
    setFloatUniform("vibrantRow0", matrix, 0)
    setFloatUniform("vibrantRow1", matrix, 4)
    setFloatUniform("vibrantRow2", matrix, 8)
    setFloatUniform("vibrantRow3", matrix, 12)
    setFloatUniform("vibrantBias", bias)
    setFloatUniform("vibrantClamp", 1.2f, 0f)
}

private fun RuntimeShader.setFloatUniform(name: String, values: FloatArray, offset: Int) {
    setFloatUniform(
        name,
        values[offset],
        values[offset + 1],
        values[offset + 2],
        values[offset + 3],
    )
}
