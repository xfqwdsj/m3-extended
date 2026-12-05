package top.ltfan.m3x.backdrop.highlight

import androidx.compose.ui.geometry.Offset
import kotlin.math.sqrt

internal fun bevelHeight(
    distance: Float,
    width: Float,
    height: Float,
    profile: HighlightProfile,
): Float {
    if (width <= 0f || height <= 0f) return 0f
    return height * profile.transform(distance / width)
}

internal fun constantWidthHeightGradient(
    distance: Float,
    width: Float,
    height: Float,
    profile: HighlightProfile,
    outwardNormal: Offset,
): Offset {
    if (width <= 0f || height <= 0f) return Offset.Zero
    val normalizedDistance = (distance / width).coerceIn(0f, 1f)
    val magnitude = height / width * profile.derivative(normalizedDistance)
    return -outwardNormal * magnitude
}

internal fun heightNormalZ(heightGradient: Offset): Float {
    val gradientSquared = heightGradient.x * heightGradient.x + heightGradient.y * heightGradient.y
    return 1f / sqrt(1f + gradientSquared)
}
