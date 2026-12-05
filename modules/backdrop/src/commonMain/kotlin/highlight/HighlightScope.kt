package top.ltfan.m3x.backdrop.highlight

import androidx.compose.ui.unit.Dp
import top.ltfan.m3x.backdrop.AngleProfile
import top.ltfan.m3x.backdrop.BackdropRenderDsl
import top.ltfan.math.AngleArc

/** Builds one immutable physical contour highlight; omitted values use [Highlight.Default]. */
@BackdropRenderDsl
public class HighlightScope internal constructor() {
    private val defaults = Highlight.Default
    public var width: Dp = defaults.width
    public var height: Dp = defaults.height
    public var profile: HighlightProfile = defaults.profile
    /** Holds the absolute angular response used as the bevel-width multiplier. */
    public var widthProfile: AngleProfile = defaults.widthProfile
    public var lights: List<HighlightLight> = defaults.lights
    public var environmentGain: Float = defaults.environmentGain
    public var reflectionDistance: Dp = defaults.reflectionDistance
    /**
     * Contains the absolute physical outward-normal arcs where lighting and reflection are
     * suppressed.
     */
    public var disabledNormalAngles: Set<AngleArc> = defaults.disabledNormalAngles
    public var environment: HighlightEnvironment = defaults.environment
    public var sampling: HighlightReflectionSampling = defaults.sampling
    public var contourColorSpread: Dp = defaults.contourColorSpread
    public var roughness: Float = defaults.roughness
    public var diffuseGain: Float = defaults.diffuseGain
    public var specularGain: Float = defaults.specularGain
    public var reflectionTint: Float = defaults.reflectionTint
    public var maximumLuminanceGain: Float = defaults.maximumLuminanceGain
    public var opacity: Float = defaults.opacity

    internal fun build(): Highlight.Contour =
        Highlight(
            width = width,
            height = height,
            profile = profile,
            widthProfile = widthProfile,
            lights = lights,
            environmentGain = environmentGain,
            reflectionDistance = reflectionDistance,
            disabledNormalAngles = disabledNormalAngles,
            opacity = opacity,
            environment = environment,
            sampling = sampling,
            roughness = roughness,
            contourColorSpread = contourColorSpread,
            diffuseGain = diffuseGain,
            specularGain = specularGain,
            reflectionTint = reflectionTint,
            maximumLuminanceGain = maximumLuminanceGain,
        )
}

/**
 * Configures a contour highlight using the same defaults and validation as its parameter
 * constructor.
 *
 * @param block the declarations used to populate the scope
 * @return the configured contour highlight
 */
@Suppress("FunctionName")
public fun Highlight(block: HighlightScope.() -> Unit): Highlight.Contour =
    HighlightScope().apply(block).build()
