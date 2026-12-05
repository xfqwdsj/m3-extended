package top.ltfan.m3x.backdrop.highlight

import androidx.compose.ui.unit.Dp
import kotlin.math.ceil

internal const val HighlightTileNeighborPadding = 1

private const val RoughnessRadiusDp = 6f
private const val ReflectionPixelFootprint = 2f

internal data class HighlightReflectionRequest(
    val mode: HighlightEnvironment,
    val distance: Dp,
    val roughness: Float,
    val contourColorSpread: Dp,
    val bandWidth: Dp,
    val maximumWidthResponse: Float,
) {
    fun roughnessRadius(density: Float): Float = (RoughnessRadiusDp * roughness) * density

    fun samplingSupport(density: Float): Float {
        val travel = distance.value * density
        val filter = ceil(roughnessRadius(density))
        val tangent = 2f * (contourColorSpread.value * density)
        val boundaryReach = (bandWidth.value * density) * maximumWidthResponse
        // The pixel footprint and the neighboring texels used in source interpolation add one
        // pixel each. Band integration starts at the boundary, up to a bevel width away.
        return (travel + filter + tangent + boundaryReach + ReflectionPixelFootprint).also {
            require(it.isFinite()) { "Highlight reflection sampling support must remain finite" }
        }
    }
}

internal fun Highlight.Contour.reflectionRequest(): HighlightReflectionRequest? {
    if (
        environment == HighlightEnvironment.None ||
            opacity == 0f ||
            width.value == 0f ||
            height.value == 0f ||
            maximumWidthResponse == 0f ||
            maximumLuminanceGain == 0f ||
            reflectionDistance.value == 0f ||
            (environmentGain == 0f && reflectionTint == 0f) ||
            disabledNormalAngles.any { it.isFull }
    )
        return null
    val fromPlane = environment == HighlightEnvironment.Plane
    return HighlightReflectionRequest(
        mode = environment,
        distance = reflectionDistance,
        roughness = roughness,
        contourColorSpread = if (fromPlane) contourColorSpread else Dp.Hairline,
        bandWidth = if (fromPlane) Dp.Hairline else width,
        maximumWidthResponse = if (fromPlane) 0f else maximumWidthResponse,
    )
}
