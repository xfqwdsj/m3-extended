package top.ltfan.m3x.backdrop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.ltfan.m3x.backdrop.highlight.Highlight
import top.ltfan.m3x.backdrop.highlight.HighlightLight
import top.ltfan.m3x.backdrop.highlight.HighlightProfile
import top.ltfan.math.degrees

internal fun uniformHighlight(
    width: Dp = 8.dp,
    height: Dp = width,
    intensity: Float = 1f,
    environmentGain: Float = 0f,
    reflectionDistance: Dp = 12.dp,
    opacity: Float = 1f,
): Highlight.Contour =
    Highlight(
        width = width,
        height = height,
        profile = HighlightProfile.Smoothstep,
        lights =
            listOf(0, 90, 180, 270).map { angle ->
                HighlightLight(angle.degrees, Color.White.copy(alpha = intensity))
            },
        diffuseGain = .48f,
        environmentGain = environmentGain,
        reflectionTint = if (environmentGain > 0f) .65f else 0f,
        reflectionDistance = reflectionDistance,
        opacity = opacity,
    )
