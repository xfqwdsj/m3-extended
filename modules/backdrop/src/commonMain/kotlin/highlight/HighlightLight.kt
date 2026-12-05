package top.ltfan.m3x.backdrop.highlight

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import top.ltfan.math.Angle

/**
 * One directional white or colored light in the screen plane.
 *
 * Angles follow the physical [Angle] convention. Color alpha is the light intensity, and extended
 * color components preserve HDR values.
 *
 * @param sourceAngle the side the light comes from
 * @param color the light color and intensity
 */
@Immutable
public data class HighlightLight(
    public val sourceAngle: Angle,
    public val color: Color = Color.White,
) {
    init {
        require(color.isSpecified) { "Light color must be specified" }
    }
}
