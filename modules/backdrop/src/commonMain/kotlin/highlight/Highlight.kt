package top.ltfan.m3x.backdrop.highlight

import androidx.annotation.FloatRange
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.ltfan.m3x.backdrop.AngleProfile
import top.ltfan.m3x.backdrop.BackdropGeometry
import top.ltfan.m3x.backdrop.BackdropImage
import top.ltfan.m3x.backdrop.BackdropImageScope
import top.ltfan.m3x.backdrop.BackdropPrimitive
import top.ltfan.m3x.backdrop.BackdropPrimitiveDrawContext
import top.ltfan.m3x.backdrop.BackdropPrimitiveInput
import top.ltfan.m3x.backdrop.BackdropPrimitiveRenderer
import top.ltfan.m3x.backdrop.BackdropRenderResources
import top.ltfan.m3x.backdrop.BackdropSampling
import top.ltfan.m3x.backdrop.RenderImageNode
import top.ltfan.m3x.backdrop.ScreenAngle
import top.ltfan.m3x.backdrop.effects.blur
import top.ltfan.m3x.backdrop.internal.BoundaryFlatness
import top.ltfan.m3x.backdrop.internal.BoundaryGeometryProvider
import top.ltfan.m3x.backdrop.internal.ShapeProvider
import top.ltfan.m3x.backdrop.isRuntimeShaderSupported
import top.ltfan.m3x.backdrop.requireAlpha
import top.ltfan.m3x.backdrop.shaderValues
import top.ltfan.math.Angle
import top.ltfan.math.AngleArc

private val DefaultBasicWidth = 1.dp
private val DefaultBevelWidth = 1.dp
private val DefaultBevelHeight = 2.8.dp
private val DefaultReflectionDistance = 16.dp
private const val DefaultColorGain = .04f
private const val DefaultEnvironmentGain = 1.8f
private const val DefaultLightIntensity = .5f
private const val DefaultSideLightIntensity = .15f
private const val DefaultDiffuseGain = .08f
private const val DefaultRoughness = .4f
private const val DefaultSpecularGain = 1f
private const val DefaultReflectionTint = .95f
private const val DefaultMaximumLuminanceGain = .18f
private val DefaultWidthProfile = AngleProfile.constant(1f)

/** Maximum curve-to-segment deviation in local pixels for contour highlights. */
public const val HighlightFlatness: Float = BoundaryFlatness

private val DefaultLights: List<HighlightLight> =
    listOf(
        defaultWhiteLight(ScreenAngle.Top, DefaultLightIntensity),
        defaultWhiteLight(ScreenAngle.Bottom, DefaultLightIntensity),
        defaultWhiteLight(ScreenAngle.Left, DefaultSideLightIntensity),
        defaultWhiteLight(ScreenAngle.Right, DefaultSideLightIntensity),
    )

private fun defaultWhiteLight(angle: Angle, intensity: Float): HighlightLight =
    HighlightLight(
        angle,
        Color(1f, 1f, 1f, intensity, ColorSpaces.LinearExtendedSrgb),
    )

/**
 * Parameters for a surface highlight. [Contour] models a three-dimensional material bevel shaded by
 * directional lights and optional environment reflection. [KeyFill] applies sharp key and fill
 * highlights with an optional diffuse pair. [FixedBand] draws a fixed-color band, and [Basic] draws
 * a uniform inner stroke.
 */
@Stable
public sealed interface Highlight {
    /** Omits the contour primitive and releases its rendering resources. */
    @Stable public data object None : Highlight

    /** Draws a uniform inner stroke in [color]. */
    @Stable
    public data class Basic(
        public val width: Dp = DefaultBasicWidth,
        @param:FloatRange(from = 0.0) public val colorGain: Float = DefaultColorGain,
        @param:FloatRange(from = 0.0, to = 1.0) public val opacity: Float = 1f,
        public val color: Color = Color.White,
    ) : Highlight {
        init {
            validateHighlightStroke(width, colorGain, opacity, color)
        }
    }

    /**
     * Draws the key/fill edge response over the resolved material color.
     *
     * The sharp key and fill are the default. [includeDiffuse] adds the wider, lower-amplitude pair
     * that forms the native long tail.
     *
     * @property width the one-point native highlight height
     * @property color tint applied to the vibrant color-matrix result
     * @property opacity scales the complete highlight
     * @property includeDiffuse includes the diffuse key/fill pair
     * @property clear selects the Clear material color matrix
     * @property angle rotates the key/fill axis from the physical top
     * @property disabledNormalAngles lists absolute outward-normal arcs that suppress shading
     */
    @Stable
    public class KeyFill(
        public val width: Dp = 1.dp,
        public val color: Color = Color.White,
        @param:FloatRange(from = 0.0, to = 1.0) public val opacity: Float = 1f,
        public val includeDiffuse: Boolean = false,
        public val clear: Boolean = false,
        public val angle: Angle = ScreenAngle.Top,
        disabledNormalAngles: Set<AngleArc> = emptySet(),
    ) : Highlight {
        public val disabledNormalAngles: Set<AngleArc> = FrozenSet(disabledNormalAngles)

        internal val exclusionUniforms: FloatArray = disabledNormalAngles.shaderValues()

        init {
            validateHighlightStroke(width, 1f, opacity, color)
        }

        public fun copy(
            width: Dp = this.width,
            color: Color = this.color,
            opacity: Float = this.opacity,
            includeDiffuse: Boolean = this.includeDiffuse,
            clear: Boolean = this.clear,
            angle: Angle = this.angle,
            disabledNormalAngles: Set<AngleArc> = this.disabledNormalAngles,
        ): KeyFill =
            KeyFill(
                width = width,
                color = color,
                opacity = opacity,
                includeDiffuse = includeDiffuse,
                clear = clear,
                angle = angle,
                disabledNormalAngles = disabledNormalAngles,
            )

        override fun equals(other: Any?): Boolean =
            this === other ||
                (other is KeyFill &&
                    width == other.width &&
                    color == other.color &&
                    opacity == other.opacity &&
                    includeDiffuse == other.includeDiffuse &&
                    clear == other.clear &&
                    angle == other.angle &&
                    disabledNormalAngles == other.disabledNormalAngles)

        override fun hashCode(): Int {
            var result = width.hashCode()
            result = 31 * result + color.hashCode()
            result = 31 * result + opacity.hashCode()
            result = 31 * result + includeDiffuse.hashCode()
            result = 31 * result + clear.hashCode()
            result = 31 * result + angle.hashCode()
            return 31 * result + disabledNormalAngles.hashCode()
        }
    }

    /**
     * Shades an inner band with a fixed color and optional Gaussian-filtered source color.
     *
     * @property width Sets the maximum inward extent of the band.
     * @property color Sets the fixed light color.
     * @property colorGain Scales the fixed light in linear color space.
     * @property opacity Scales the output opacity.
     * @property environmentEnabled Enables sampling of the supplied environment image.
     * @property blurRadius Sets the Gaussian blur radius. Zero samples the image directly.
     * @property environmentGain Scales the sampled light in linear color space.
     * @property lightAngle Sets the axis of the default two-sided directional response.
     * @property widthProfile Overrides the default width response with an absolute-angle profile.
     * @property strengthProfile Overrides the fixed light's default strength response.
     * @property disabledNormalAngles Lists absolute outward-normal arcs that suppress shading.
     * @throws IllegalArgumentException if a width, radius or gain is negative or non-finite, the
     *   color is unspecified, or opacity is outside `[0, 1]`
     */
    @Stable
    public class FixedBand(
        public val width: Dp = 1.2.dp,
        public val color: Color = Color.White,
        public val colorGain: Float = DefaultColorGain,
        public val opacity: Float = 1f,
        public val environmentEnabled: Boolean = false,
        public val blurRadius: Dp = 12.dp,
        public val environmentGain: Float = 1.46f,
        public val lightAngle: Angle = ScreenAngle.Top,
        public val widthProfile: AngleProfile? = null,
        public val strengthProfile: AngleProfile? = null,
        disabledNormalAngles: Set<AngleArc> = emptySet(),
    ) : Highlight {
        public val disabledNormalAngles: Set<AngleArc> = FrozenSet(disabledNormalAngles)

        internal val exclusionUniforms: FloatArray = this.disabledNormalAngles.shaderValues()

        init {
            validateHighlightStroke(width, colorGain, opacity, color)
            require(blurRadius.value.isFinite() && blurRadius.value >= 0f) {
                "Blur radius must be finite and non-negative"
            }
            require(environmentGain.isFinite() && environmentGain >= 0f) {
                "Environment gain must be finite and non-negative"
            }
        }

        /** Returns this configuration with the supplied changes. */
        public fun copy(
            width: Dp = this.width,
            color: Color = this.color,
            colorGain: Float = this.colorGain,
            opacity: Float = this.opacity,
            environmentEnabled: Boolean = this.environmentEnabled,
            blurRadius: Dp = this.blurRadius,
            environmentGain: Float = this.environmentGain,
            lightAngle: Angle = this.lightAngle,
            widthProfile: AngleProfile? = this.widthProfile,
            strengthProfile: AngleProfile? = this.strengthProfile,
            disabledNormalAngles: Set<AngleArc> = this.disabledNormalAngles,
        ): FixedBand =
            FixedBand(
                width,
                color,
                colorGain,
                opacity,
                environmentEnabled,
                blurRadius,
                environmentGain,
                lightAngle,
                widthProfile,
                strengthProfile,
                disabledNormalAngles,
            )

        override fun equals(other: Any?): Boolean =
            this === other ||
                (other is FixedBand &&
                    width == other.width &&
                    color == other.color &&
                    colorGain == other.colorGain &&
                    opacity == other.opacity &&
                    environmentEnabled == other.environmentEnabled &&
                    blurRadius == other.blurRadius &&
                    environmentGain == other.environmentGain &&
                    lightAngle == other.lightAngle &&
                    widthProfile == other.widthProfile &&
                    strengthProfile == other.strengthProfile &&
                    disabledNormalAngles == other.disabledNormalAngles)

        override fun hashCode(): Int {
            var result = width.hashCode()
            result = 31 * result + color.hashCode()
            result = 31 * result + colorGain.hashWithCanonicalZero()
            result = 31 * result + opacity.hashWithCanonicalZero()
            result = 31 * result + environmentEnabled.hashCode()
            result = 31 * result + blurRadius.hashCode()
            result = 31 * result + environmentGain.hashWithCanonicalZero()
            result = 31 * result + lightAngle.hashCode()
            result = 31 * result + widthProfile.hashCode()
            result = 31 * result + strengthProfile.hashCode()
            return 31 * result + disabledNormalAngles.hashCode()
        }
    }

    /**
     * A physical bevel on the inside of the surface.
     *
     * The radial [profile] controls the bevel rise, while [widthProfile] controls how the physical
     * bevel width varies around the boundary. The derived surface normal determines the diffuse and
     * specular response to [lights].
     *
     * @param width the inward distance from zero height to full height
     * @param height the full bevel height
     * @param profile the radial height response
     * @param widthProfile the absolute angular response used as a width multiplier
     * @param lights the directional lights that shade the bevel
     * @param environmentGain the brightness contributed by the environment
     * @param reflectionDistance the maximum environment reflection travel distance
     * @param disabledNormalAngles absolute physical outward-normal arcs where lighting and
     *   reflection are suppressed
     * @param opacity the final highlight opacity
     * @param environment the environment reflection model
     * @param sampling the plane-ray pixel integration mode
     * @param roughness the uniform reflection broadening within `0..1`
     * @param diffuseGain the non-negative scalar for the broad Lambert light response
     * @param specularGain the non-negative scalar for the concentrated mirror light response
     * @param reflectionTint the amount of reflected color mixed into the lit bevel
     * @param maximumLuminanceGain the maximum added light relative to SDR white
     * @param contourColorSpread the plane-reflection color spread radius along the contour tangent
     */
    @Stable
    public class Contour
    public constructor(
        public val width: Dp = DefaultBevelWidth,
        public val height: Dp = DefaultBevelHeight,
        public val profile: HighlightProfile = HighlightProfile.Default,
        public val widthProfile: AngleProfile = DefaultWidthProfile,
        lights: List<HighlightLight> = DefaultLights,
        @param:FloatRange(from = 0.0) public val environmentGain: Float = DefaultEnvironmentGain,
        public val reflectionDistance: Dp = DefaultReflectionDistance,
        disabledNormalAngles: Set<AngleArc> = emptySet(),
        @param:FloatRange(from = 0.0, to = 1.0) public val opacity: Float = 1f,
        public val environment: HighlightEnvironment = HighlightEnvironment.None,
        public val sampling: HighlightReflectionSampling = HighlightReflectionSampling.Projected,
        @param:FloatRange(from = 0.0, to = 1.0) public val roughness: Float = DefaultRoughness,
        @param:FloatRange(from = 0.0) public val diffuseGain: Float = DefaultDiffuseGain,
        @param:FloatRange(from = 0.0) public val specularGain: Float = DefaultSpecularGain,
        @param:FloatRange(from = 0.0, to = 1.0)
        public val reflectionTint: Float = DefaultReflectionTint,
        @param:FloatRange(from = 0.0)
        public val maximumLuminanceGain: Float = DefaultMaximumLuminanceGain,
        public val contourColorSpread: Dp = 0.dp,
    ) : Highlight {
        public val lights: List<HighlightLight> = FrozenList(lights)

        /**
         * Contains closed clockwise outward-normal arcs in physical screen coordinates where
         * lighting and reflection are suppressed.
         */
        public val disabledNormalAngles: Set<AngleArc> = FrozenSet(disabledNormalAngles)

        internal val exclusionUniforms: FloatArray = disabledNormalAngles.shaderValues()

        init {
            require(width.value.isFinite() && width.value >= 0f) {
                "width must be finite and non-negative"
            }
            require(height.value.isFinite() && height.value >= 0f) {
                "height must be finite and non-negative"
            }
            require(contourColorSpread.value.isFinite() && contourColorSpread.value >= 0f) {
                "contourColorSpread must be finite and non-negative"
            }
            require(roughness.isFinite() && roughness in 0f..1f) {
                "roughness must be finite and within 0..1"
            }
            require(diffuseGain.isFinite() && diffuseGain >= 0f) {
                "diffuseGain must be finite and non-negative"
            }
            require(specularGain.isFinite() && specularGain >= 0f) {
                "specularGain must be finite and non-negative"
            }
            require(reflectionTint in 0f..1f) { "reflectionTint must be within 0..1" }
            require(maximumLuminanceGain.isFinite() && maximumLuminanceGain >= 0f) {
                "maximumLuminanceGain must be finite and non-negative"
            }
            require(environmentGain.isFinite() && environmentGain >= 0f) {
                "environmentGain must be finite and non-negative"
            }
            require(reflectionDistance.value.isFinite() && reflectionDistance.value >= 0f) {
                "reflectionDistance must be finite and non-negative"
            }
            require(opacity.isFinite() && opacity in 0f..1f) {
                "opacity must be finite and between 0 and 1"
            }
        }

        internal val maximumWidthResponse: Float
            get() = widthProfile.maximumResponse

        internal val hasVariableWidth: Boolean
            get() = !widthProfile.isConstant

        public fun copy(
            width: Dp = this.width,
            height: Dp = this.height,
            profile: HighlightProfile = this.profile,
            widthProfile: AngleProfile = this.widthProfile,
            lights: List<HighlightLight> = this.lights,
            environmentGain: Float = this.environmentGain,
            reflectionDistance: Dp = this.reflectionDistance,
            disabledNormalAngles: Set<AngleArc> = this.disabledNormalAngles,
            opacity: Float = this.opacity,
            environment: HighlightEnvironment = this.environment,
            sampling: HighlightReflectionSampling = this.sampling,
            roughness: Float = this.roughness,
            diffuseGain: Float = this.diffuseGain,
            specularGain: Float = this.specularGain,
            reflectionTint: Float = this.reflectionTint,
            maximumLuminanceGain: Float = this.maximumLuminanceGain,
            contourColorSpread: Dp = this.contourColorSpread,
        ): Contour =
            Contour(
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
                diffuseGain = diffuseGain,
                specularGain = specularGain,
                reflectionTint = reflectionTint,
                maximumLuminanceGain = maximumLuminanceGain,
                contourColorSpread = contourColorSpread,
            )

        public operator fun component1(): Dp = width

        public operator fun component2(): Dp = height

        public operator fun component3(): HighlightProfile = profile

        public operator fun component4(): AngleProfile = widthProfile

        public operator fun component5(): List<HighlightLight> = lights

        public operator fun component6(): Float = environmentGain

        public operator fun component7(): Dp = reflectionDistance

        public operator fun component8(): Set<AngleArc> = disabledNormalAngles

        public operator fun component9(): Float = opacity

        public operator fun component10(): HighlightEnvironment = environment

        public operator fun component11(): HighlightReflectionSampling = sampling

        public operator fun component12(): Float = roughness

        public operator fun component13(): Float = diffuseGain

        public operator fun component14(): Float = specularGain

        public operator fun component15(): Float = reflectionTint

        public operator fun component16(): Float = maximumLuminanceGain

        public operator fun component17(): Dp = contourColorSpread

        override fun equals(other: Any?): Boolean =
            this === other ||
                (other is Contour &&
                    width == other.width &&
                    height == other.height &&
                    profile == other.profile &&
                    widthProfile == other.widthProfile &&
                    lights == other.lights &&
                    environmentGain == other.environmentGain &&
                    reflectionDistance == other.reflectionDistance &&
                    disabledNormalAngles == other.disabledNormalAngles &&
                    opacity == other.opacity &&
                    environment == other.environment &&
                    sampling == other.sampling &&
                    roughness == other.roughness &&
                    diffuseGain == other.diffuseGain &&
                    specularGain == other.specularGain &&
                    reflectionTint == other.reflectionTint &&
                    maximumLuminanceGain == other.maximumLuminanceGain &&
                    contourColorSpread == other.contourColorSpread)

        override fun hashCode(): Int {
            var result = width.hashCode()
            result = 31 * result + height.hashCode()
            result = 31 * result + profile.hashCode()
            result = 31 * result + widthProfile.hashCode()
            result = 31 * result + lights.hashCode()
            result = 31 * result + environmentGain.hashWithCanonicalZero()
            result = 31 * result + reflectionDistance.hashCode()
            result = 31 * result + disabledNormalAngles.hashCode()
            result = 31 * result + opacity.hashWithCanonicalZero()
            result = 31 * result + environment.hashCode()
            result = 31 * result + sampling.hashCode()
            result = 31 * result + roughness.hashWithCanonicalZero()
            result = 31 * result + diffuseGain.hashWithCanonicalZero()
            result = 31 * result + specularGain.hashWithCanonicalZero()
            result = 31 * result + reflectionTint.hashWithCanonicalZero()
            result = 31 * result + maximumLuminanceGain.hashWithCanonicalZero()
            result = 31 * result + contourColorSpread.hashCode()
            return result
        }

        override fun toString(): String =
            "Highlight.Contour(width=$width, height=$height, profile=$profile, " +
                "widthProfile=$widthProfile, lights=$lights, environmentGain=$environmentGain, " +
                "reflectionDistance=$reflectionDistance, disabledNormalAngles=$disabledNormalAngles, " +
                "opacity=$opacity, environment=$environment, sampling=$sampling, " +
                "roughness=$roughness, diffuseGain=$diffuseGain, " +
                "specularGain=$specularGain, reflectionTint=$reflectionTint, " +
                "maximumLuminanceGain=$maximumLuminanceGain, contourColorSpread=$contourColorSpread)"
    }

    public companion object {
        @Stable public val Default: Contour = Contour()
    }
}

/**
 * Creates a [Highlight.Contour] with the supplied physical bevel configuration.
 *
 * @param width the inward distance from zero height to full height
 * @param height the full bevel height
 * @param profile the radial height response
 * @param widthProfile the absolute angular response used as a width multiplier
 * @param lights the directional lights that shade the bevel
 * @param environmentGain the brightness contributed by the environment
 * @param reflectionDistance the maximum environment reflection travel distance
 * @param disabledNormalAngles absolute physical outward-normal arcs where lighting and reflection
 *   are suppressed
 * @param opacity the final highlight opacity
 * @param environment the environment reflection model
 * @param sampling the plane-ray pixel integration mode
 * @param roughness the uniform reflection broadening within `0..1`
 * @param diffuseGain the non-negative scalar for the broad Lambert light response
 * @param specularGain the non-negative scalar for the concentrated mirror light response
 * @param reflectionTint the amount of reflected color mixed into the lit bevel
 * @param maximumLuminanceGain the maximum added light relative to SDR white
 * @param contourColorSpread the plane-reflection color spread radius along the contour tangent
 * @return the configured contour highlight
 */
@Suppress("FunctionName")
public fun Highlight(
    width: Dp = DefaultBevelWidth,
    height: Dp = DefaultBevelHeight,
    profile: HighlightProfile = HighlightProfile.Default,
    widthProfile: AngleProfile = DefaultWidthProfile,
    lights: List<HighlightLight> = DefaultLights,
    @FloatRange(from = 0.0) environmentGain: Float = DefaultEnvironmentGain,
    reflectionDistance: Dp = DefaultReflectionDistance,
    disabledNormalAngles: Set<AngleArc> = emptySet(),
    @FloatRange(from = 0.0, to = 1.0) opacity: Float = 1f,
    environment: HighlightEnvironment = HighlightEnvironment.None,
    sampling: HighlightReflectionSampling = HighlightReflectionSampling.Projected,
    @FloatRange(from = 0.0, to = 1.0) roughness: Float = DefaultRoughness,
    @FloatRange(from = 0.0) diffuseGain: Float = DefaultDiffuseGain,
    @FloatRange(from = 0.0) specularGain: Float = DefaultSpecularGain,
    @FloatRange(from = 0.0, to = 1.0) reflectionTint: Float = DefaultReflectionTint,
    @FloatRange(from = 0.0) maximumLuminanceGain: Float = DefaultMaximumLuminanceGain,
    contourColorSpread: Dp = 0.dp,
): Highlight.Contour =
    Highlight.Contour(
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
        diffuseGain = diffuseGain,
        specularGain = specularGain,
        reflectionTint = reflectionTint,
        maximumLuminanceGain = maximumLuminanceGain,
        contourColorSpread = contourColorSpread,
    )

private fun validateHighlightStroke(
    width: Dp,
    colorGain: Float,
    opacity: Float,
    color: Color,
) {
    require(width.value.isFinite() && width.value >= 0f) {
        "width must be finite and non-negative"
    }
    require(colorGain.isFinite() && colorGain >= 0f) {
        "colorGain must be finite and non-negative"
    }
    require(opacity.isFinite() && opacity in 0f..1f) {
        "opacity must be finite and between 0 and 1"
    }
    require(color.isSpecified) { "Highlight color must be specified" }
}

private class FrozenSet<T>(elements: Set<T>) : AbstractSet<T>() {
    private val values: Set<T> = elements.toSet()
    override val size: Int
        get() = values.size

    override fun contains(element: T): Boolean = values.contains(element)

    override fun iterator(): Iterator<T> = values.toList().iterator()
}

private class FrozenList<T>(elements: List<T>) : AbstractList<T>() {
    private val values: List<T> = elements.toList()

    override val size: Int
        get() = values.size

    override fun get(index: Int): T = values[index]
}

/** Appends a highlight with its configured fixed or directional lighting. */
public fun BackdropImageScope.highlight(
    config: Highlight,
    alpha: Float = 1f,
) {
    if (config === Highlight.None) return
    highlightWithConfig({ config }, null, alpha)
}

/**
 * Appends a highlight with [environment] available as a lighting source. [Highlight.Contour]
 * supports environment reflection, and [Highlight.FixedBand] supports Gaussian-filtered source
 * color. Each configuration controls whether it samples the image.
 *
 * @param config the highlight and its lighting settings
 * @param environment the source image in surface coordinates
 * @param alpha the opacity multiplier for the contour shading
 */
public fun BackdropImageScope.highlight(
    config: Highlight,
    environment: BackdropImage,
    alpha: Float = 1f,
) {
    highlightWithConfig({ config }, environment, alpha)
}

/**
 * Appends a physical bevel with [environment] available as its reflection source.
 *
 * @param config the bevel lighting and reflection settings
 * @param environment the source image in surface coordinates
 * @param alpha the opacity multiplier for the bevel shading
 */
public fun BackdropImageScope.highlight(
    config: Highlight.Contour,
    environment: BackdropImage,
    alpha: Float = 1f,
): Unit = highlightWithConfig({ config }, environment, alpha)

/**
 * Configures a physical contour highlight in declaration order.
 *
 * @param environment the source image for configurations that enable environment reflection
 * @param alpha the opacity multiplier for the contour shading
 * @param block the contour configuration
 */
public fun BackdropImageScope.highlight(
    environment: BackdropImage? = null,
    alpha: Float = 1f,
    block: HighlightScope.() -> Unit,
) {
    highlightWithConfig({ Highlight(block) }, environment, alpha)
}

internal fun BackdropImageScope.highlightWithConfig(
    config: () -> Highlight,
    environment: BackdropImage?,
    alpha: Float = 1f,
) {
    requireAlpha(alpha)
    environment?.let(::checkImage)
    if (alpha == 0f) return
    val fixedBand = derivedStateOf(structuralEqualityPolicy()) { config() is Highlight.FixedBand }
    if (fixedBand.value) {
        val primitive =
            ContourHighlightPrimitive(
                config,
                boundaryGeometryCache,
                alpha,
                overlaysDestination = true,
            )
        val node =
            if (environment == null || !isRuntimeShaderSupported()) {
                RenderImageNode.Primitive(primitive, emptyList())
            } else fixedBandHighlightNode(primitive, environment)
        drawPrimitive(node, 1f, BlendMode.SrcOver)
        return
    }
    val destination = current
    val primitive = ContourHighlightPrimitive(config, boundaryGeometryCache, alpha)
    val destinationInput = BackdropPrimitiveInput(destination)
    if (environment == null || !isRuntimeShaderSupported()) {
        selectPrimitive(
            RenderImageNode.Primitive(
                primitive,
                listOf(destinationInput),
                includesFirstInputBounds = true,
            ),
        )
        return
    }
    val reflection =
        derivedStateOf(structuralEqualityPolicy()) {
            (config() as? Highlight.Contour)?.reflectionRequest()
        }
    selectPrimitive(
        RenderImageNode.DeferredPrimitive(listOf(destination, environment)) { geometry ->
            val request = reflection.value
            val inputs =
                if (request != null) {
                    val support = request.samplingSupport(geometry.density.density)
                    val surface = Rect(Offset.Zero, geometry.size)
                    val sampling = BackdropSampling { output ->
                        val visible = output.intersect(surface)
                        if (visible.isEmpty) Rect.Zero
                        else visible.inflate(support + HighlightTileNeighborPadding)
                    }
                    listOf(destinationInput, BackdropPrimitiveInput(environment, sampling))
                } else listOf(destinationInput)
            RenderImageNode.Primitive(primitive, inputs, includesFirstInputBounds = true)
        },
    )
}

private fun BackdropImageScope.fixedBandHighlightNode(
    primitive: ContourHighlightPrimitive,
    environment: BackdropImage,
): RenderImageNode.DeferredPrimitive {
    val radius =
        derivedStateOf(structuralEqualityPolicy()) {
            (primitive.config() as? Highlight.FixedBand)
                ?.takeIf {
                    it.environmentEnabled &&
                        it.environmentGain > 0f &&
                        it.opacity > 0f &&
                        it.width.value > 0f &&
                        it.widthProfile?.maximumResponse != 0f &&
                        it.disabledNormalAngles.none(AngleArc::isFull)
                }
                ?.blurRadius
        }
    val interiorWeight = image {
        paint(CompositingStrategy.Auto) { room ->
            drawRect(Color.White, size = room.size, alpha = 2f / 3f)
        }
        clip()
    }
    val filtered = image {
        replace(environment)
        mask(interiorWeight, inverse = true)
        effects { blur((radius.value ?: 0.dp).toPx()) }
    }
    return RenderImageNode.DeferredPrimitive(listOf(environment, filtered)) {
        val source =
            when (radius.value?.value) {
                null -> null
                0f -> environment
                else -> filtered
            }
        RenderImageNode.Primitive(primitive, listOfNotNull(source?.let(::BackdropPrimitiveInput)))
    }
}

private data class ContourHighlightPrimitive(
    val config: () -> Highlight,
    val boundaryProvider: BoundaryGeometryProvider?,
    val alpha: Float,
    val overlaysDestination: Boolean = false,
) : BackdropPrimitive<ContourHighlightPrimitive> {
    override fun bounds(geometry: BackdropGeometry): Rect = Rect(Offset.Zero, geometry.size)

    override fun createRenderer(
        resources: BackdropRenderResources,
    ): BackdropPrimitiveRenderer<ContourHighlightPrimitive> = Renderer(resources, boundaryProvider)

    private class Renderer(
        resources: BackdropRenderResources,
        boundaryProvider: BoundaryGeometryProvider?,
    ) : BackdropPrimitiveRenderer<ContourHighlightPrimitive> {
        private val renderer = ContourHighlightRenderer(resources, boundaryProvider)
        private var outlineShape: Shape? = null
        private var outlineProvider: ShapeProvider? = null

        override fun draw(
            scope: DrawScope,
            primitive: ContourHighlightPrimitive,
            context: BackdropPrimitiveDrawContext,
        ) {
            val destination = if (primitive.overlaysDestination) null else context.input(0)
            destination?.draw(scope)
            val config = primitive.config()
            if (
                config === Highlight.None ||
                    (config is Highlight.FixedBand) != primitive.overlaysDestination
            ) {
                renderer.refresh()
                return
            }
            val shape = context.shape
            if (outlineShape != shape) {
                outlineShape = shape
                outlineProvider = ShapeProvider { shape }
            }
            renderer.draw(
                scope,
                config,
                checkNotNull(outlineProvider)
                    .shape
                    .createOutline(context.size, context.layoutDirection, context.density),
                context,
                destination,
                environment =
                    (if (primitive.overlaysDestination) 0 else 1).let { index ->
                        context.inputBounds.getOrNull(index)?.let { context.input(index) }
                    },
                alpha = primitive.alpha,
            )
        }

        override fun refresh() {
            renderer.refresh()
        }

        override fun release() {
            renderer.release()
        }
    }
}

private fun Float.hashWithCanonicalZero(): Int = if (this == 0f) 0 else hashCode()
