package top.ltfan.m3x.demo

import kotlinx.serialization.Serializable
import top.ltfan.m3x.backdrop.highlight.HighlightEnvironment
import top.ltfan.m3x.backdrop.highlight.HighlightReflectionSampling
import top.ltfan.m3x.datastore.annotation.Store
import top.ltfan.m3x.demo.generated.resources.MR
import top.ltfan.m3x.demo.generated.resources.demo_background_adaptation
import top.ltfan.m3x.demo.generated.resources.demo_blur_radius
import top.ltfan.m3x.demo.generated.resources.demo_brightness
import top.ltfan.m3x.demo.generated.resources.demo_chromatic_aberration
import top.ltfan.m3x.demo.generated.resources.demo_contrast
import top.ltfan.m3x.demo.generated.resources.demo_custom_directional_width_curve
import top.ltfan.m3x.demo.generated.resources.demo_depth_effect
import top.ltfan.m3x.demo.generated.resources.demo_dimming_opacity
import top.ltfan.m3x.demo.generated.resources.demo_edge
import top.ltfan.m3x.demo.generated.resources.demo_edge_highlight
import top.ltfan.m3x.demo.generated.resources.demo_glass_profile
import top.ltfan.m3x.demo.generated.resources.demo_hdr_background_patch
import top.ltfan.m3x.demo.generated.resources.demo_hdr_background_patch_description
import top.ltfan.m3x.demo.generated.resources.demo_highlight_angle
import top.ltfan.m3x.demo.generated.resources.demo_highlight_blur_radius
import top.ltfan.m3x.demo.generated.resources.demo_highlight_color_gain
import top.ltfan.m3x.demo.generated.resources.demo_highlight_diffuse_gain
import top.ltfan.m3x.demo.generated.resources.demo_highlight_environment
import top.ltfan.m3x.demo.generated.resources.demo_highlight_environment_gain
import top.ltfan.m3x.demo.generated.resources.demo_highlight_environment_none
import top.ltfan.m3x.demo.generated.resources.demo_highlight_environment_parallel_light_band
import top.ltfan.m3x.demo.generated.resources.demo_highlight_environment_plane
import top.ltfan.m3x.demo.generated.resources.demo_highlight_height
import top.ltfan.m3x.demo.generated.resources.demo_highlight_max_luminance_gain
import top.ltfan.m3x.demo.generated.resources.demo_highlight_opacity
import top.ltfan.m3x.demo.generated.resources.demo_highlight_reflection_tint
import top.ltfan.m3x.demo.generated.resources.demo_highlight_roughness
import top.ltfan.m3x.demo.generated.resources.demo_highlight_sampling
import top.ltfan.m3x.demo.generated.resources.demo_highlight_sampling_integrated
import top.ltfan.m3x.demo.generated.resources.demo_highlight_sampling_projected
import top.ltfan.m3x.demo.generated.resources.demo_highlight_specular_gain
import top.ltfan.m3x.demo.generated.resources.demo_highlight_type
import top.ltfan.m3x.demo.generated.resources.demo_highlight_width
import top.ltfan.m3x.demo.generated.resources.demo_highlight_width_falloff
import top.ltfan.m3x.demo.generated.resources.demo_highlight_width_from
import top.ltfan.m3x.demo.generated.resources.demo_highlight_width_to
import top.ltfan.m3x.demo.generated.resources.demo_inner_shadow
import top.ltfan.m3x.demo.generated.resources.demo_inner_shadow_opacity
import top.ltfan.m3x.demo.generated.resources.demo_inner_shadow_radius
import top.ltfan.m3x.demo.generated.resources.demo_interior_light_opacity
import top.ltfan.m3x.demo.generated.resources.demo_light_radius
import top.ltfan.m3x.demo.generated.resources.demo_lighting
import top.ltfan.m3x.demo.generated.resources.demo_normal_mix
import top.ltfan.m3x.demo.generated.resources.demo_optics
import top.ltfan.m3x.demo.generated.resources.demo_refraction_amount
import top.ltfan.m3x.demo.generated.resources.demo_refraction_height
import top.ltfan.m3x.demo.generated.resources.demo_saturation
import top.ltfan.m3x.demo.generated.resources.demo_shadow
import top.ltfan.m3x.demo.generated.resources.demo_shadow_offset
import top.ltfan.m3x.demo.generated.resources.demo_shadow_opacity
import top.ltfan.m3x.demo.generated.resources.demo_shadow_radius
import top.ltfan.m3x.demo.generated.resources.demo_shadows
import top.ltfan.m3x.demo.generated.resources.demo_tint_opacity
import top.ltfan.m3x.demo.generated.resources.demo_vibrancy
import top.ltfan.m3x.resource.Resource
import top.ltfan.m3x.settingspage.RangeBasedNumberInfo
import top.ltfan.m3x.settingspage.SettingsResetMode
import top.ltfan.m3x.settingspage.SettingsResources
import top.ltfan.m3x.settingspage.annotation.FiniteFloat
import top.ltfan.m3x.settingspage.annotation.SettingsItem
import top.ltfan.m3x.settingspage.annotation.SettingsItemType
import top.ltfan.m3x.settingspage.annotation.SettingsStore
import top.ltfan.m3x.settingspage.annotation.SettingsValue
import top.ltfan.math.CubicBezier
import top.ltfan.math.UnitCurve

@Serializable
@SettingsStore(resetMode = SettingsResetMode.Menu)
@Store(name = "backdrop-lab", codec = DemoJsonCodec::class)
data class LabParameters(
    @SettingsItem(LabOpticsLabel::class, type = SettingsItemType.Category)
    val optics: Optics = Optics(),
    @SettingsItem(LabEdgeLabel::class, type = SettingsItemType.Category) val edge: Edge = Edge(),
    @SettingsItem(LabShadowsLabel::class, type = SettingsItemType.Category)
    val shadows: Shadows = Shadows(),
    @SettingsItem(LabLightingLabel::class, type = SettingsItemType.Category)
    val lighting: Lighting = Lighting(),
) {
    @Serializable
    data class Optics(
        @SettingsItem(LabGlassLabel::class) val glass: Boolean = true,
        @SettingsItem(LabNormalMixLabel::class)
        @FiniteFloat(RangeBasedNumberInfo.Type.Slider, 0f, 1f, .01f)
        val normalMix: Float = 0f,
        @SettingsItem(LabBlurRadiusLabel::class)
        @FiniteFloat(RangeBasedNumberInfo.Type.Slider, 0.0f, 64.0f, 1.0f)
        val blurRadius: Float = DemoBackdropDefaults.BLUR_RADIUS,
        @SettingsItem(LabRefractionHeightLabel::class, dependsOn = ["customLens"])
        @FiniteFloat(RangeBasedNumberInfo.Type.Slider, 0.0f, 48.0f, 1.0f)
        val refractionHeight: Float = DemoBackdropDefaults.REFRACTION_HEIGHT,
        @SettingsItem(LabRefractionAmountLabel::class, dependsOn = ["customLens"])
        @FiniteFloat(RangeBasedNumberInfo.Type.Slider, 0.0f, 96.0f, 1.0f)
        val refractionAmount: Float = DemoBackdropDefaults.REFRACTION_AMOUNT,
        @SettingsItem(LabTintAlphaLabel::class)
        @FiniteFloat(RangeBasedNumberInfo.Type.Slider, 0.0f, 1.0f, 0.01f)
        val tintAlpha: Float = DemoBackdropDefaults.TINT_ALPHA,
        @SettingsItem(LabDimmingAlphaLabel::class)
        @FiniteFloat(RangeBasedNumberInfo.Type.Slider, 0.0f, 1.0f, 0.01f)
        val dimmingAlpha: Float = DemoBackdropDefaults.DIMMING_ALPHA,
        @SettingsItem(LabBrightnessLabel::class)
        @FiniteFloat(RangeBasedNumberInfo.Type.Slider, -1.0f, 1.0f, 0.01f)
        val brightness: Float = DemoBackdropDefaults.BRIGHTNESS,
        @SettingsItem(LabContrastLabel::class)
        @FiniteFloat(RangeBasedNumberInfo.Type.Slider, 0.0f, 2.0f, 0.01f)
        val contrast: Float = DemoBackdropDefaults.CONTRAST,
        @SettingsItem(LabSaturationLabel::class)
        @FiniteFloat(RangeBasedNumberInfo.Type.Slider, 0.0f, 2.0f, 0.01f)
        val saturation: Float = DemoBackdropDefaults.SATURATION,
        @SettingsItem(LabDepthEffectLabel::class, dependsOn = ["customLens"])
        val depthEffect: Boolean = false,
        @SettingsItem(LabChromaticAberrationLabel::class, dependsOn = ["customLens"])
        val chromaticAberration: Boolean = false,
        @SettingsItem(LabVibrancyLabel::class) val vibrancy: Boolean = false,
        @SettingsItem(LabAdaptiveLabel::class) val adaptive: Boolean = false,
        @SettingsItem(LabHdrBackgroundLabel::class) val hdrBackground: Boolean = false,
    ) {
        val customLens: Boolean
            get() = !glass
    }

    @Serializable
    data class Edge(
        @SettingsItem(LabHighlightWidthLabel::class, dependsOn = ["highlight"])
        @FiniteFloat(RangeBasedNumberInfo.Type.Slider, 0.0f, 8.0f, 0.01f)
        val highlightWidth: Float = 1f,
        @SettingsItem(LabHighlightHeightLabel::class, dependsOn = ["contour"])
        @FiniteFloat(RangeBasedNumberInfo.Type.Slider, 0.0f, 8.0f, 0.01f)
        val highlightHeight: Float = DemoBackdropDefaults.highlight.height.value,
        @SettingsItem(
            LabHighlightReflectionDistanceLabel::class,
            dependsOn = ["reflectsEnvironment"],
        )
        @FiniteFloat(RangeBasedNumberInfo.Type.Slider, 0.0f, 64.0f, 1.0f)
        val highlightReflectionDistance: Float =
            DemoBackdropDefaults.highlight.reflectionDistance.value,
        @SettingsItem(LabHighlightLightIntensityLabel::class, dependsOn = ["lightGain"])
        @FiniteFloat(RangeBasedNumberInfo.Type.Slider, 0.0f, 2.0f, 0.01f)
        val highlightLightIntensity: Float = DemoBackdropDefaults.primaryLightIntensity,
        @SettingsItem(LabHighlightEnvironmentGainLabel::class, dependsOn = ["reflectsEnvironment"])
        @FiniteFloat(RangeBasedNumberInfo.Type.Slider, 0.0f, 2.0f, 0.01f)
        val highlightEnvironmentGain: Float = DemoBackdropDefaults.highlight.environmentGain,
        @SettingsItem(LabHighlightEnvironmentLabel::class, dependsOn = ["contour"])
        val highlightEnvironment: DemoHighlightEnvironment = DemoHighlightEnvironment.None,
        @SettingsItem(LabHighlightSamplingLabel::class, dependsOn = ["reflectsEnvironment"])
        val highlightSampling: DemoHighlightReflectionSampling =
            DemoHighlightReflectionSampling.Projected,
        @SettingsItem(LabHighlightRoughnessLabel::class, dependsOn = ["contour"])
        @FiniteFloat(RangeBasedNumberInfo.Type.Slider, 0.0f, 1.0f, 0.01f)
        val highlightRoughness: Float = DemoBackdropDefaults.highlight.roughness,
        @SettingsItem(LabHighlightDiffuseGainLabel::class, dependsOn = ["contour"])
        @FiniteFloat(RangeBasedNumberInfo.Type.Slider, 0.0f, 1.0f, 0.01f)
        val highlightDiffuseGain: Float = DemoBackdropDefaults.highlight.diffuseGain,
        @SettingsItem(LabHighlightMaximumLuminanceGainLabel::class, dependsOn = ["contour"])
        @FiniteFloat(RangeBasedNumberInfo.Type.Slider, 0.0f, 2.0f, 0.01f)
        val highlightMaximumLuminanceGain: Float =
            DemoBackdropDefaults.highlight.maximumLuminanceGain,
        @SettingsItem(LabHighlightReflectionTintLabel::class, dependsOn = ["reflectsEnvironment"])
        @FiniteFloat(RangeBasedNumberInfo.Type.Slider, 0.0f, 1.0f, 0.01f)
        val highlightReflectionTint: Float = DemoBackdropDefaults.highlight.reflectionTint,
        @SettingsItem(LabHighlightSpecularGainLabel::class, dependsOn = ["contour"])
        @FiniteFloat(RangeBasedNumberInfo.Type.Slider, 0.0f, 2.0f, 0.01f)
        val highlightSpecularGain: Float = DemoBackdropDefaults.highlight.specularGain,
        @SettingsItem(LabHighlightAlphaLabel::class, dependsOn = ["highlight"])
        @FiniteFloat(RangeBasedNumberInfo.Type.Slider, 0.0f, 1.0f, 0.01f)
        val highlightAlpha: Float = 1f,
        @SettingsItem(LabHighlightAngleLabel::class, dependsOn = ["directional"])
        @FiniteFloat(RangeBasedNumberInfo.Type.Slider, 0.0f, 360.0f, 1.0f)
        val highlightAngle: Float =
            DemoBackdropDefaults.highlight.lights.first().sourceAngle.degrees.toFloat(),
        @SettingsItem(LabHighlightWidthFromLabel::class, dependsOn = ["contour"])
        @FiniteFloat(RangeBasedNumberInfo.Type.Slider, 0.0f, 2.0f, 0.01f)
        val highlightWidthFrom: Float = 1f,
        @SettingsItem(LabHighlightWidthToLabel::class, dependsOn = ["contour"])
        @FiniteFloat(RangeBasedNumberInfo.Type.Slider, 0.0f, 2.0f, 0.01f)
        val highlightWidthTo: Float = 1f,
        @SettingsItem(LabCustomHighlightWidthCurveLabel::class, dependsOn = ["contour"])
        val customHighlightWidthCurve: Boolean = false,
        @SettingsItem(
            LabHighlightWidthFalloffLabel::class,
            dependsOn = ["contour", "customHighlightWidthCurve"],
        )
        @FiniteFloat(RangeBasedNumberInfo.Type.Slider, 1.0f, 3.0f, 0.01f)
        val highlightWidthFalloff: Float = DemoBackdropDefaults.HIGHLIGHT_WIDTH_FALLOFF,
        @SettingsItem(LabHighlightLabel::class) val highlight: Boolean = true,
        @SettingsItem(LabHighlightTypeLabel::class, dependsOn = ["highlight"])
        val highlightType: DemoHighlightType = DemoHighlightType.KeyFill,
    ) {
        val contour: Boolean
            get() = highlight && highlightType == DemoHighlightType.Contour

        val reflectsEnvironment: Boolean
            get() = contour && highlightEnvironment != DemoHighlightEnvironment.None

        val directional: Boolean
            get() = highlight && highlightType != DemoHighlightType.Basic

        val lightGain: Boolean
            get() = highlight && highlightType != DemoHighlightType.KeyFill
    }

    @Serializable
    data class Shadows(
        @SettingsItem(LabShadowRadiusLabel::class, dependsOn = ["shadow"])
        @FiniteFloat(RangeBasedNumberInfo.Type.Slider, 0.0f, 64.0f, 1.0f)
        val shadowRadius: Float = DemoBackdropDefaults.SHADOW_RADIUS,
        @SettingsItem(LabShadowOpacityLabel::class, dependsOn = ["shadow"])
        @FiniteFloat(RangeBasedNumberInfo.Type.Slider, 0.0f, 1.0f, 0.001f)
        val shadowOpacity: Float = DemoBackdropDefaults.SHADOW_OPACITY,
        @SettingsItem(LabShadowOffsetLabel::class, dependsOn = ["shadow"])
        @FiniteFloat(RangeBasedNumberInfo.Type.Slider, -32.0f, 32.0f, 1.0f)
        val shadowOffset: Float = DemoBackdropDefaults.SHADOW_OFFSET,
        @SettingsItem(LabInnerRadiusLabel::class, dependsOn = ["innerShadow"])
        @FiniteFloat(RangeBasedNumberInfo.Type.Slider, 0.0f, 64.0f, 1.0f)
        val innerRadius: Float = DemoBackdropDefaults.INNER_RADIUS,
        @SettingsItem(LabInnerOpacityLabel::class, dependsOn = ["innerShadow"])
        @FiniteFloat(RangeBasedNumberInfo.Type.Slider, 0.0f, 1.0f, 0.01f)
        val innerOpacity: Float = DemoBackdropDefaults.INNER_OPACITY,
        @SettingsItem(LabShadowLabel::class) val shadow: Boolean = true,
        @SettingsItem(LabInnerShadowLabel::class) val innerShadow: Boolean = false,
    )

    @Serializable
    data class Lighting(
        @SettingsItem(LabLightRadiusLabel::class, dependsOn = ["lighting"])
        @FiniteFloat(RangeBasedNumberInfo.Type.Slider, 40.0f, 400.0f, 1.0f)
        val lightRadius: Float = DemoBackdropDefaults.LIGHT_RADIUS,
        @SettingsItem(LabInteriorAlphaLabel::class, dependsOn = ["lighting"])
        @FiniteFloat(RangeBasedNumberInfo.Type.Slider, 0.0f, 1.0f, 0.01f)
        val interiorAlpha: Float = DemoBackdropDefaults.INTERIOR_ALPHA,
        @SettingsItem(LabLightingLabel::class) val lighting: Boolean = true,
    )
}

@Serializable
enum class DemoHighlightEnvironment(
    override val label: Resource<String>,
    internal val environment: HighlightEnvironment,
) : SettingsResources {
    @SettingsValue
    None(demoResource(MR.strings.demo_highlight_environment_none), HighlightEnvironment.None),
    @SettingsValue
    Plane(demoResource(MR.strings.demo_highlight_environment_plane), HighlightEnvironment.Plane),
    @SettingsValue
    ParallelLightBand(
        demoResource(MR.strings.demo_highlight_environment_parallel_light_band),
        HighlightEnvironment.ParallelLightBand,
    ),
}

@Serializable
enum class DemoHighlightReflectionSampling(
    override val label: Resource<String>,
    internal val sampling: HighlightReflectionSampling,
) : SettingsResources {
    @SettingsValue
    Projected(
        demoResource(MR.strings.demo_highlight_sampling_projected),
        HighlightReflectionSampling.Projected,
    ),
    @SettingsValue
    Integrated(
        demoResource(MR.strings.demo_highlight_sampling_integrated),
        HighlightReflectionSampling.Integrated,
    ),
}

internal fun highlightWidthCurve(falloff: Float): UnitCurve {
    val exponent = falloff.coerceIn(1f, 3f)
    return when {
        exponent == 1f -> UnitCurve.Linear
        exponent <= 2f -> {
            val fraction = exponent - 1f
            CubicBezier.unit(
                    1f / 3f,
                    (1f - fraction) / 3f,
                    2f / 3f,
                    (2f - fraction) / 3f,
                )
                .asUnitCurve()
        }
        else -> CubicBezier.unit(1f / 3f, 0f, 2f / 3f, (3f - exponent) / 3f).asUnitCurve()
    }
}

object LabBlurRadiusLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_blur_radius)
}

object LabRefractionHeightLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_refraction_height)
}

object LabRefractionAmountLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_refraction_amount)
}

object LabTintAlphaLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_tint_opacity)
}

object LabDimmingAlphaLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_dimming_opacity)
}

object LabBrightnessLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_brightness)
}

object LabContrastLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_contrast)
}

object LabSaturationLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_saturation)
}

object LabDepthEffectLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_depth_effect)
}

object LabChromaticAberrationLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_chromatic_aberration)
}

object LabVibrancyLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_vibrancy)
}

object LabAdaptiveLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_background_adaptation)
}

object LabHighlightWidthLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_highlight_width)
}

object LabHighlightHeightLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_highlight_height)
}

object LabHighlightReflectionDistanceLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_highlight_blur_radius)
}

object LabHighlightLightIntensityLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_highlight_color_gain)
}

object LabHighlightEnvironmentGainLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_highlight_environment_gain)
}

object LabHighlightEnvironmentLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_highlight_environment)
}

object LabHighlightSamplingLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_highlight_sampling)
}

object LabHighlightRoughnessLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_highlight_roughness)
}

object LabHighlightDiffuseGainLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_highlight_diffuse_gain)
}

object LabHighlightMaximumLuminanceGainLabel : SettingsResources {
    override val label: Resource<String> =
        demoResource(MR.strings.demo_highlight_max_luminance_gain)
}

object LabHighlightReflectionTintLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_highlight_reflection_tint)
}

object LabHighlightSpecularGainLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_highlight_specular_gain)
}

object LabHighlightAlphaLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_highlight_opacity)
}

object LabHighlightAngleLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_highlight_angle)
}

object LabHighlightWidthFromLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_highlight_width_from)
}

object LabHighlightWidthToLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_highlight_width_to)
}

object LabCustomHighlightWidthCurveLabel : SettingsResources {
    override val label: Resource<String> =
        demoResource(MR.strings.demo_custom_directional_width_curve)
}

object LabHighlightWidthFalloffLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_highlight_width_falloff)
}

object LabHighlightLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_edge_highlight)
}

object LabHighlightTypeLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_highlight_type)
}

object LabHdrBackgroundLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_hdr_background_patch)
    override val description: Resource<String?> =
        demoResource(
            MR.strings.demo_hdr_background_patch_description,
        )
}

object LabShadowRadiusLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_shadow_radius)
}

object LabShadowOpacityLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_shadow_opacity)
}

object LabShadowOffsetLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_shadow_offset)
}

object LabInnerRadiusLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_inner_shadow_radius)
}

object LabInnerOpacityLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_inner_shadow_opacity)
}

object LabShadowLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_shadow)
}

object LabInnerShadowLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_inner_shadow)
}

object LabLightRadiusLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_light_radius)
}

object LabInteriorAlphaLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_interior_light_opacity)
}

object LabLightingLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_lighting)
}

object LabOpticsLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_optics)
}

object LabEdgeLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_edge)
}

object LabShadowsLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_shadows)
}

object LabGlassLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_glass_profile)
}

object LabNormalMixLabel : SettingsResources {
    override val label: Resource<String> = demoResource(MR.strings.demo_normal_mix)
}
