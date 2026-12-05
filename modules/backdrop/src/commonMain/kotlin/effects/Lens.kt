package top.ltfan.m3x.backdrop.effects

import androidx.annotation.FloatRange
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import top.ltfan.m3x.backdrop.BackdropEffectScope
import top.ltfan.m3x.backdrop.BackdropEffectScopeImpl
import top.ltfan.m3x.backdrop.BackdropLens
import top.ltfan.m3x.backdrop.RuntimeShader
import top.ltfan.m3x.backdrop.internal.BoundaryGeometry
import top.ltfan.m3x.backdrop.internal.BoundaryGeometryCache
import top.ltfan.m3x.backdrop.internal.RoundedRectRefractionShader
import top.ltfan.m3x.backdrop.internal.RoundedRectRefractionWithDispersionShader
import top.ltfan.m3x.backdrop.internal.bindBoundary
import top.ltfan.m3x.backdrop.internal.contourLensSampling
import top.ltfan.m3x.backdrop.internal.lensRefractionShader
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
): Unit = applyLens(refractionHeight, refractionAmount, depthEffect, chromaticAberration)

private fun BackdropEffectScope.applyLens(
    refractionHeight: Float,
    refractionAmount: Float,
    depthEffect: Boolean,
    chromaticAberration: Boolean,
    boundaries: BoundaryGeometryCache? = null,
) {
    require(refractionHeight.isFinite() && refractionHeight >= 0f) {
        "refractionHeight must be finite and non-negative."
    }
    require(refractionAmount.isFinite()) {
        "refractionAmount must be finite."
    }
    if (!isRuntimeShaderSupported()) return
    if (refractionHeight == 0f || refractionAmount == 0f) return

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
    val sampling =
        if (radii != null)
            lensSampling(effectSize, radii, refractionHeight, refractionAmount, chromaticAberration)
        else
            requireNotNull(contour)
                .sampling(effectSize, refractionHeight, refractionAmount, chromaticAberration)
    val bind: RuntimeShader.() -> Unit = {
        val extension = scope.extension
        setFloatUniform("size", effectSize.width, effectSize.height)
        if (radii != null) setFloatUniform("cornerRadii", radii)
        contour?.bind(this, refractionHeight)
        setFloatUniform("origin", extension.left, extension.top)
        setFloatUniform("refractionHeight", refractionHeight)
        setFloatUniform("refractionAmount", -refractionAmount)
        setFloatUniform("depthEffect", if (depthEffect) 1f else 0f)
    }
    if (contour != null) {
        runtimeShaderEffect("Lens", contour.shader(chromaticAberration), "content", sampling, bind)
    } else {
        val program =
            if (chromaticAberration) RoundedRectRefractionWithDispersionShader
            else RoundedRectRefractionShader
        runtimeShaderEffect("Lens", program, "content", sampling, bind)
    }
}

internal class ContourLens(private val boundary: BoundaryGeometry) {
    private val capacity = shaderUniformCapacity(boundary.segmentCount)
    private val groupSize = boundary.segmentGroupSize(capacity)

    private val singleSample by lazy { createShader(dispersion = false) }
    private val dispersed by lazy { createShader(dispersion = true) }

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

    fun shader(dispersion: Boolean): String = if (dispersion) dispersed else singleSample

    private fun createShader(dispersion: Boolean): String {
        val functions =
            boundary.shaderFunctions(
                capacity,
                groupSize,
                unrollConvexSupportSearch = boundary.segmentCount <= 8,
            )
        val search =
            if (boundary.isAnalytic) "nearestBoundaryWithPosition(point, closest)"
            else "nearestBoundaryWithPosition(point, refractionHeight, closest)"
        return lensRefractionShader(
            contourRefractionBoundary(functions, search),
            dispersion,
            skipInterior = true,
        )
    }

    fun bind(shader: RuntimeShader, height: Float) {
        boundary.bindBoundary(shader, capacity, groupSize)
        val interior = contourSafeInterior(boundary, height)
        shader.setFloatUniform(
            "safeInterior",
            interior.left,
            interior.top,
            interior.right,
            interior.bottom,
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
    lens(
        config.refractionHeight.toPx(),
        config.refractionAmount.toPx(),
        config.depthEffect,
        config.chromaticAberration,
    )

internal fun BackdropEffectScope.lens(config: BackdropLens, boundaries: BoundaryGeometryCache) =
    applyLens(
        config.refractionHeight.toPx(),
        config.refractionAmount.toPx(),
        config.depthEffect,
        config.chromaticAberration,
        boundaries,
    )

private fun contourSafeInterior(boundary: BoundaryGeometry, height: Float): Rect {
    val margin = height + maxOf(1f, boundary.coordinateScale * .000002f)
    return boundary.contourFreeBounds.deflate(margin).takeUnless { it.isEmpty } ?: Rect.Zero
}

private fun contourRefractionBoundary(functions: String, search: String): String =
    """
$functions
float3 refractionBoundary(float2 point, float2 centeredCoord) {
  float2 closest;
  return $search;
}
"""
