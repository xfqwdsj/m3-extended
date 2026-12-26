package top.ltfan.m3x.demo

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.ltfan.m3x.backdrop.BackdropBlur
import top.ltfan.m3x.backdrop.highlight.Highlight
import top.ltfan.m3x.backdrop.highlight.HighlightLight
import top.ltfan.m3x.material.backdrop.BackdropPresets
import top.ltfan.math.degrees

/** Shared sources for the demo's adjustable Backdrop defaults. */
internal object DemoBackdropDefaults {
    val highlight = Highlight.Default
    private val sideLightRatio = highlight.lights[2].color.alpha / highlight.lights[0].color.alpha
    val primaryLightIntensity: Float = highlight.lights.first().color.alpha

    const val BLUR_RADIUS = 4.0f
    const val REFRACTION_HEIGHT = 12.0f
    const val REFRACTION_AMOUNT = 24.0f
    const val TINT_ALPHA = 0.4f
    const val DIMMING_ALPHA = 0.0f
    const val BRIGHTNESS = 0.0f
    const val CONTRAST = 1.0f
    const val SATURATION = 1.0f

    const val HIGHLIGHT_WIDTH_FALLOFF = 3.0f

    const val SHADOW_RADIUS = 16.0f
    const val SHADOW_OPACITY = 0.1f
    const val SHADOW_OFFSET = 2.6666667f
    const val INNER_RADIUS = 24.0f
    const val INNER_OPACITY = 0.15f

    const val LIGHT_RADIUS = 160.0f
    const val INTERIOR_ALPHA = 0.15f

    val controlBlurRadius = BackdropPresets.liquidGlass().control.style.blur!!.invoke().radius.value
    val panelBlurRadius = BackdropPresets.liquidGlass().panel.style.blur!!.invoke().radius.value
    val scrollEdgeBlurRadius =
        BackdropPresets.liquidGlass().scrollEdge.style.blur!!.invoke().radius.value
    const val SCROLL_EDGE_PLATEAU = 24.0f
    const val SCROLL_EDGE_FADE = 24.0f
    const val HDR_HEADROOM = 4.0f
    const val HDR_REFRESH_INTERVAL_MS = 200.0f
    const val HDR_WHITE_INTENSITY = 4.0f

    fun highlightLights(angle: Float, intensity: Float): List<HighlightLight> =
        listOf(
            light(angle, intensity),
            light(angle + 180f, intensity),
            light(angle + 90f, intensity * sideLightRatio),
            light(angle - 90f, intensity * sideLightRatio),
        )

    private fun light(angle: Float, intensity: Float): HighlightLight {
        val colorChannel = intensity.coerceAtLeast(1f)
        val alpha = intensity.coerceIn(0f, 1f)
        return HighlightLight(
            angle.degrees,
            Color(colorChannel, colorChannel, colorChannel, alpha, ColorSpaces.LinearExtendedSrgb),
        )
    }
}

internal val BackdropBlur.radius: Dp
    get() =
        when (this) {
            BackdropBlur.None -> 0.dp
            is BackdropBlur.Uniform -> radius
            is BackdropBlur.Progressive -> radius
            is BackdropBlur.LayeredProgressive -> radius
        }
