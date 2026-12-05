package top.ltfan.m3x.compose.shape

import androidx.compose.ui.geometry.Rect

/** Returns the axis-aligned bounds of a circle in Compose coordinates. */
public fun circleBounds(centerX: Double, centerY: Double, radius: Double): Rect =
    Rect(
        (centerX - radius).toFloat(),
        (centerY - radius).toFloat(),
        (centerX + radius).toFloat(),
        (centerY + radius).toFloat(),
    )
