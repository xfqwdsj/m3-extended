package top.ltfan.m3x.backdrop.effects

import androidx.annotation.FloatRange
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import org.intellij.lang.annotations.Language
import top.ltfan.m3x.backdrop.BackdropEffectScope
import top.ltfan.m3x.backdrop.BackdropEffectScopeImpl
import top.ltfan.m3x.backdrop.BackdropLens
import top.ltfan.m3x.backdrop.BackdropSampling
import top.ltfan.m3x.backdrop.RuntimeShader
import top.ltfan.m3x.backdrop.internal.BoundaryGeometry
import top.ltfan.m3x.backdrop.internal.BoundaryGeometryCache
import top.ltfan.m3x.backdrop.internal.bindBoundary
import top.ltfan.m3x.backdrop.internal.contourLensSampling
import top.ltfan.m3x.backdrop.internal.lensSampling
import top.ltfan.m3x.backdrop.internal.shaderUniformCapacity
import top.ltfan.m3x.backdrop.isRuntimeShaderSupported

/**
 * Refracts near the resolved silhouette. Rectangles and circular corners use an analytic path.
 *
 * @param refractionHeight the non-negative band thickness in pixels
 * @param refractionAmount the signed displacement in pixels. Positive values sample toward the
 *   interior, negative values reverse the displacement, and zero disables refraction.
 * @param depthEffect whether to include a center-relative component in the refraction direction
 * @param chromaticAberration whether to displace color channels separately
 */
public fun BackdropEffectScope.lens(
    @FloatRange(from = 0.0) refractionHeight: Float,
    refractionAmount: Float,
    depthEffect: Boolean = false,
    chromaticAberration: Boolean = false,
    @FloatRange(from = 0.0) outerRefractionHeight: Float = 0f,
    outerRefractionAmount: Float = 0f,
    @FloatRange(from = 0.0, to = 1.0) refractionOpacity: Float = 0.6f,
): Unit =
    applyLens(
        refractionHeight,
        refractionAmount,
        depthEffect,
        chromaticAberration,
        outerRefractionHeight,
        outerRefractionAmount,
        refractionOpacity,
    )

private fun BackdropEffectScope.applyLens(
    refractionHeight: Float,
    refractionAmount: Float,
    depthEffect: Boolean,
    chromaticAberration: Boolean,
    outerRefractionHeight: Float,
    outerRefractionAmount: Float,
    refractionOpacity: Float,
    boundaries: BoundaryGeometryCache? = null,
    normalMix: Float = 0f,
) {
    require(refractionHeight.isFinite() && refractionHeight >= 0f) {
        "refractionHeight must be finite and non-negative."
    }
    require(refractionAmount.isFinite()) {
        "refractionAmount must be finite."
    }
    require(outerRefractionHeight.isFinite() && outerRefractionHeight >= 0f) {
        "outerRefractionHeight must be finite and non-negative."
    }
    require(outerRefractionAmount.isFinite()) { "outerRefractionAmount must be finite." }
    require(refractionOpacity.isFinite() && refractionOpacity in 0f..1f) {
        "refractionOpacity must be finite and within 0..1."
    }
    if (!isRuntimeShaderSupported()) return
    val innerActive = refractionHeight > 0f && refractionAmount != 0f
    val outerActive =
        outerRefractionHeight > 0f && outerRefractionAmount != 0f && refractionOpacity > 0f
    if (!innerActive && !outerActive) return

    val effectSize = size
    if (effectSize.isEmpty()) return
    val scope = this as BackdropEffectScopeImpl
    val cache = boundaries ?: scope.boundaryGeometryCache
    val entry = cache.resolve(shape, effectSize, layoutDirection, this)
    val resolved =
        entry.memoized(LensResolvedBoundaryKey) {
            ResolvedLensBoundary(entry.geometry, effectSize)
        }
    val boundary = resolved.geometry
    if (boundary.isEmpty) return
    val radii = resolved.radii
    val contour = if (radii == null) resolved.contour else null
    val interactionHeight = maxOf(refractionHeight, outerRefractionHeight)
    val directionScale = lensDirectionBound(depthEffect)
    val baseSampling =
        if (radii != null)
            lensSampling(
                effectSize,
                radii,
                interactionHeight,
                refractionAmount * directionScale,
                chromaticAberration,
            )
        else
            requireNotNull(contour)
                .sampling(
                    effectSize,
                    interactionHeight,
                    refractionAmount * directionScale,
                    chromaticAberration,
                )
    val outerSupport = abs(outerRefractionAmount) * directionScale
    val sampling = BackdropSampling { output ->
        baseSampling.requiredInput(output).inflate(outerSupport + 1f)
    }
    val bind: RuntimeShader.() -> Unit = {
        (val left, val top) = scope.extension
        setFloatUniform("size", effectSize.width, effectSize.height)
        if (radii != null) setFloatUniform("cornerRadii", radii)
        contour?.bind(this, interactionHeight)
        setFloatUniform("origin", left, top)
        setFloatUniform("refractionHeight", refractionHeight)
        setFloatUniform("refractionAmount", -refractionAmount)
        setFloatUniform("outerRefractionHeight", outerRefractionHeight)
        setFloatUniform("outerRefractionAmount", outerRefractionAmount)
        setFloatUniform("outerRefractionOpacity", refractionOpacity)
        setFloatUniform("normalMix", normalMix)
        setFloatUniform("depthEffect", if (depthEffect) 1f else 0f)
    }
    if (contour != null) {
        runtimeShaderEffect(
            "Lens",
            contour.shaderSource(chromaticAberration),
            "content",
            sampling,
            bind,
        )
    } else {
        val refractionShader =
            if (chromaticAberration) RoundedRectRefractionWithDispersionShader
            else RoundedRectRefractionShader
        runtimeShaderEffect("Lens", refractionShader, "content", sampling, bind)
    }
}

internal class ContourLens(private val boundary: BoundaryGeometry) {
    private val capacity = shaderUniformCapacity(boundary.segmentCount)
    private val groupSize = boundary.segmentGroupSize(capacity)

    @get:Language("AGSL")
    private val singleSampleShaderSource by lazy {
        contourLensShader(boundary, capacity, groupSize, dispersion = false)
    }
    @get:Language("AGSL")
    private val dispersedShaderSource by lazy {
        contourLensShader(boundary, capacity, groupSize, dispersion = true)
    }

    private val samplingRegions: List<Rect> by lazy {
        if (boundary.isAnalytic || (groupSize == 0 && boundary.usesConvexSupport)) {
            listOf(boundary.bounds)
        } else if (groupSize > 0) {
            val groups = boundary.segmentGroupBounds(capacity, groupSize)
            List((boundary.segmentCount + groupSize - 1) / groupSize) { index ->
                val base = index * 4
                Rect(groups[base], groups[base + 1], groups[base + 2], groups[base + 3])
            }
        } else {
            val segments = boundary.cpuGeometry().segments
            List(boundary.segmentCount) { index ->
                val base = index * 4
                Rect(
                    minOf(segments[base], segments[base + 2]),
                    minOf(segments[base + 1], segments[base + 3]),
                    maxOf(segments[base], segments[base + 2]),
                    maxOf(segments[base + 1], segments[base + 3]),
                )
            }
        }
    }

    fun sampling(
        size: Size,
        height: Float,
        amount: Float,
        dispersion: Boolean,
    ) =
        contourLensSampling(
            size,
            samplingRegions,
            contourSafeInterior(boundary, height),
            height,
            amount,
            dispersion,
            boundary.coordinateScale,
        )

    @Language("AGSL")
    fun shaderSource(dispersion: Boolean): String =
        if (dispersion) dispersedShaderSource else singleSampleShaderSource

    fun bind(shader: RuntimeShader, height: Float) {
        boundary.bindBoundary(shader, capacity, groupSize)
        (val left, val top, val right, val bottom) = contourSafeInterior(boundary, height)
        shader.setFloatUniform(
            "safeInterior",
            left,
            top,
            right,
            bottom,
        )
    }
}

internal class ResolvedLensBoundary(val geometry: BoundaryGeometry, size: Size) {
    val radii: FloatArray? =
        geometry.circularCornerRadii?.takeIf {
            geometry.bounds == Rect(Offset.Zero, size) &&
                it.all { radius -> radius <= size.minDimension / 2f }
        }
    val contour: ContourLens by lazy { ContourLens(geometry) }
}

private object LensResolvedBoundaryKey

/**
 * Applies dp distances with the same shape, validation and platform contract as the pixel overload.
 */
public fun BackdropEffectScope.lens(config: BackdropLens): Unit =
    lens(config, (this as BackdropEffectScopeImpl).boundaryGeometryCache)

internal fun BackdropEffectScope.lens(config: BackdropLens, boundaries: BoundaryGeometryCache) =
    config.resolve(size.minDimension / density).let {
        (val innerHeight, val innerAmount, val outerHeight, val outerAmount, val opacity) ->
        applyLens(
            innerHeight.toPx(),
            innerAmount.toPx(),
            config.depthEffect,
            config.chromaticAberration,
            outerHeight.toPx(),
            outerAmount.toPx(),
            opacity,
            boundaries = boundaries,
            normalMix = config.normalMix,
        )
    }

internal data class ResolvedBackdropLens(
    val innerHeight: Dp,
    val innerAmount: Dp,
    val outerHeight: Dp,
    val outerAmount: Dp,
    val opacity: Float,
)

internal fun BackdropLens.resolve(minimumDimensionDp: Float): ResolvedBackdropLens =
    when (profile) {
        BackdropLens.Profile.Custom ->
            ResolvedBackdropLens(
                refractionHeight,
                refractionAmount,
                outerRefractionHeight,
                outerRefractionAmount,
                refractionOpacity,
            )
        BackdropLens.Profile.Regular -> {
            val innerExtent = minimumDimensionDp.takeIf { it.isFinite() && it > 0f } ?: 48f
            ResolvedBackdropLens(
                innerHeight = min(innerExtent * .25f, 20f).dp,
                innerAmount = min(innerExtent * .5f, 60f).dp,
                outerHeight = max(16f, innerExtent * .2f).dp,
                outerAmount = max(16f, innerExtent * .25f).dp,
                opacity = .6f,
            )
        }
        BackdropLens.Profile.Clear -> {
            ResolvedBackdropLens(
                innerHeight = 18.dp,
                innerAmount = 32.5.dp,
                outerHeight = 0.dp,
                outerAmount = 0.dp,
                opacity = 0f,
            )
        }
    }

private fun contourSafeInterior(boundary: BoundaryGeometry, height: Float): Rect {
    val margin = height + maxOf(1f, boundary.coordinateScale * .000002f)
    return boundary.contourFreeBounds.deflate(margin).takeUnless { it.isEmpty } ?: Rect.Zero
}

/** The boundary normal and additive center direction can align. */
internal fun lensDirectionBound(depthEffect: Boolean): Float = if (depthEffect) 2f else 1f
