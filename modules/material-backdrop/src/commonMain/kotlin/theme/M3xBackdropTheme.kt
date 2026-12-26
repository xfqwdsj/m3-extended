package top.ltfan.m3x.material.backdrop.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import top.ltfan.m3x.backdrop.BackdropBlur
import top.ltfan.m3x.backdrop.BackdropBlurFill
import top.ltfan.m3x.backdrop.BackdropDarkOptics
import top.ltfan.m3x.backdrop.BackdropDownsample
import top.ltfan.m3x.backdrop.BackdropFace
import top.ltfan.m3x.backdrop.BackdropFill
import top.ltfan.m3x.backdrop.BackdropHost
import top.ltfan.m3x.backdrop.BackdropLens
import top.ltfan.m3x.backdrop.BackdropRamp
import top.ltfan.m3x.backdrop.BackdropRampAnchors
import top.ltfan.m3x.backdrop.BackdropRenderScope
import top.ltfan.m3x.backdrop.BackdropStyle
import top.ltfan.m3x.backdrop.effects.lens
import top.ltfan.m3x.backdrop.highlight.Highlight
import top.ltfan.m3x.backdrop.interaction.InteractionLighting
import top.ltfan.m3x.backdrop.shadow.InnerShadow
import top.ltfan.m3x.backdrop.shadow.Shadow
import top.ltfan.m3x.material.MaterialSurfaceRole
import top.ltfan.m3x.material.MaterialSurfaceStyle
import top.ltfan.m3x.material.backdrop.BackdropIndicatorEffects

/** Selects whether a material uses its supplied colors or adapts to the local SDR background. */
public enum class BackdropAdaptation {
    /** Uses the material's supplied colors without local appearance sampling. */
    Fixed,

    /** Samples the local background and adapts the material's appearance. */
    Background,
}

/**
 * A complete material configuration. [style] supplies the parameterized optical defaults: blur,
 * color controls, vibrancy, lens, blur fill, edge bleed, face color, fill, decorations, receiving
 * light opacity, and page insets. Explicit component effects replace the complete optical chain. A
 * null style fill brush selects Material tinting; an explicit transparent brush preserves the
 * source without tint. [tint] uses the component's Material color when unspecified. [dimmingAlpha]
 * darkens rich media underneath Clear glass. [adaptation] enables local background sampling when
 * set to [BackdropAdaptation.Background]. The default is [BackdropAdaptation.Fixed], which keeps
 * the supplied Material colors and skips appearance readback. [adaptiveContentColor] applies when
 * background adaptation is enabled. [ramp] shapes progressive blur when requested by a scroll edge
 * or explicit surface resolution. [render] replaces the complete render graph when supplied; the
 * surface then uses that declaration instead of the parameterized defaults and leaves appearance
 * sampling to the caller. Each adapted surface owns its local thumbnail and result; [BackdropHost]
 * batches readbacks for those surfaces.
 */
@Immutable
public data class M3xBackdropMaterial(
    public val style: BackdropStyle = RegularControlStyle,
    public val tint: Color = Color.Unspecified,
    public val tintAlpha: Float = 0.4f,
    /**
     * Alpha of the fallback tint, used wherever blur contributes nothing: without a captured
     * source, and on a scroll edge whose blur is turned off.
     */
    public val fallbackAlpha: Float = 0.6f,
    public val dimmingAlpha: Float = 0f,
    public val adaptation: BackdropAdaptation = BackdropAdaptation.Fixed,
    public val adaptiveContentColor: Boolean = false,
    /** Whether this role emits and receives shared interaction light. */
    public val interactiveLighting: Boolean = true,
    /**
     * Default ramp for automatic progressive blur and caller-requested progressive filling.
     * Explicit style blur and fill configurations retain their own ramps.
     */
    public val ramp: BackdropRamp = BackdropRamp(),
    /**
     * Optional complete render declaration. It replaces the built-in graph, including tint, fill,
     * decorations, and appearance sampling. Surface insets still use [style], and the call site's
     * background alpha applies to the completed background.
     */
    public val render: (BackdropRenderScope.() -> Unit)? = null,
    /** Optional dialog dimming color selected from the environment's dark appearance. */
    public val dialogScrim: ((dark: Boolean) -> Color)? = null,
) : MaterialSurfaceStyle

/**
 * Optical recipes independent of component roles. Regular Small and Clear follow the boundary
 * normal. Regular Medium and Large share the same face, shadow and lens with `normalMix = 0.5f`.
 */
public object GlassMaterials {
    public val RegularSmall: M3xBackdropMaterial =
        M3xBackdropMaterial(style = RegularControlStyle, tintAlpha = 0f)
    public val RegularMedium: M3xBackdropMaterial =
        M3xBackdropMaterial(
            style = RegularPanelStyle,
            tintAlpha = 0f,
            dialogScrim = { dark -> Color.Black.copy(alpha = if (dark) .2f else .08f) },
        )
    public val RegularLarge: M3xBackdropMaterial = RegularMedium
    /** Press-driven indicator over the control's exported image. */
    public val Indicator: BackdropIndicatorEffects = BackdropIndicatorEffects { progress ->
        lens(10.dp.toPx() * progress, 14.dp.toPx() * progress, chromaticAberration = true)
    }
    public val Clear: M3xBackdropMaterial =
        RegularSmall.copy(
            style =
                RegularControlStyle {
                    blur = {
                        BackdropBlur.Uniform(.75.dp, downsample = BackdropDownsample.Adaptive)
                    }
                    lens = { BackdropLens(0.dp, 0.dp, profile = BackdropLens.Profile.Clear) }
                    blurFill = { BackdropBlurFill.None }
                    face = { ClearFace }
                    darkOptics = { BackdropDarkOptics.None }
                    highlight = { Highlight.KeyFill(includeDiffuse = true, clear = true) }
                    shadow = { Shadow.None }
                },
        )
}

/** Theme controls for emitted interaction light color, radius, and availability. */
@Immutable
public data class M3xBackdropLighting(
    public val enabled: Boolean = true,
    public val radius: Dp = 160.dp,
    public val color: Color = Color.White,
)

/**
 * Glass Regular defaults organized by material role. Every role keeps its supplied theme colors;
 * background adaptation is an explicit material choice.
 */
@Immutable
public data class M3xBackdropTheme(
    public val control: M3xBackdropMaterial = GlassMaterials.RegularSmall,
    public val panel: M3xBackdropMaterial = GlassMaterials.RegularMedium,
    /** Set to null to follow the panel, including subsequent theme overrides. */
    public val menu: M3xBackdropMaterial? = null,
    /** Set to null for sheets to follow the panel. */
    public val largePanel: M3xBackdropMaterial? = GlassMaterials.RegularLarge,

    /**
     * The default decorative surface keeps the Regular panel's face and shared lighting. It
     * disables blur, refraction, highlights and shadows so the component owns its elevation.
     */
    public val surface: M3xBackdropMaterial =
        M3xBackdropMaterial(
            style = SurfaceStyle,
            tintAlpha = 0.6f,
        ),
    /** Uses the component's inverse Material container and a stable supplied foreground. */
    public val inversePanel: M3xBackdropMaterial =
        panel.copy(
            tintAlpha = 0.8f,
            fallbackAlpha = 0.8f,
            adaptation = BackdropAdaptation.Fixed,
            adaptiveContentColor = false,
        ),
    /**
     * The scroll edge: a progressive blur and fill over the content that scrolls beneath a bar. The
     * fill carries legibility, so the radius stays modest and the tint can stay translucent.
     */
    public val scrollEdge: M3xBackdropMaterial =
        M3xBackdropMaterial(
            style = ScrollEdgeStyle,
            tintAlpha = 0.6f,
            fallbackAlpha = 0.8f,
            interactiveLighting = false,
            ramp = ScrollEdgeRamp,
        ),
    public val lighting: M3xBackdropLighting = M3xBackdropLighting(),
    /** Wide optical response of the tab bar with the control shadow. */
    public val floatingBarRollOff: Float = .65f,
    /** Applied to the floating bar indicator unless the caller supplies its own effects. */
    public val indicatorEffects: BackdropIndicatorEffects = GlassMaterials.Indicator,
) {
    public fun material(role: MaterialSurfaceRole): M3xBackdropMaterial =
        when (role) {
            MaterialSurfaceRole.Control -> control
            MaterialSurfaceRole.Panel -> panel
            MaterialSurfaceRole.Menu -> menu ?: panel
            MaterialSurfaceRole.LargePanel -> largePanel ?: panel
            MaterialSurfaceRole.Surface -> surface
            MaterialSurfaceRole.InversePanel -> inversePanel
            MaterialSurfaceRole.ScrollEdge -> scrollEdge
        }
}

// The exterior pass composites the optical shadow profile at 30% strength.
private const val ExteriorShadowOpacity = .3f

internal const val DefaultPanelNormalMix = .5f

private fun regularLens(normalMix: Float) =
    BackdropLens(0.dp, 0.dp, profile = BackdropLens.Profile.Regular, normalMix = normalMix)

private val RegularControlStyle = BackdropStyle.Default {
    fill = { BackdropFill(Color.Unspecified) }
    blur = { BackdropBlur.Uniform(5.dp, downsample = BackdropDownsample.Adaptive) }
    vibrancy = { 1f }
    lens = { regularLens(0f) }
    blurFill = {
        BackdropBlurFill(
            radius = 8.dp,
            lighten = .9f,
            normal = .5f,
        )
    }
    face = { RegularFace }
    darkOptics = { RegularDarkOptics }
    highlight = { Highlight.KeyFill(includeDiffuse = true) }
    interactionLighting = { InteractionLighting.Config() }
    shadow = { Shadow(4.dp, DpOffset(0.dp, 8.dp), Color.Black, .04f * ExteriorShadowOpacity) }
}
private val RegularPanelStyle = RegularControlStyle {
    lens = { regularLens(DefaultPanelNormalMix) }
    darkOptics = { RegularDarkOptics.copy(face = RegularDarkFace.copy(luminanceRollOff = .65f)) }
    shadow = { Shadow(24.dp, DpOffset(0.dp, 8.dp), Color.Black, .6f * ExteriorShadowOpacity) }
}
private val SurfaceStyle = RegularPanelStyle {
    blur = { BackdropBlur.None }
    lens = { BackdropLens.None }
    highlight = { Highlight.None }
    shadow = { Shadow.None }
    innerShadow = { InnerShadow.None }
}
private val ScrollEdgeStyle = BackdropStyle.Default {
    fill = { BackdropFill(Color.Unspecified) }
    blur = { BackdropBlur.Uniform(8.dp) }
    interactionLighting = { InteractionLighting.Config() }
    highlight = { Highlight.None }
    shadow = { Shadow.None }
}

private val RegularFace =
    BackdropFace(
        saturation = 1.2f,
        black = .4f,
        white = 1.03f,
        fill = Color.White.copy(alpha = .2f),
    )

private val RegularDarkFace =
    BackdropFace(
        saturation = 1.3f,
        black = .125f,
        white = 1.125f,
        luminanceRollOff = .4f,
    )

private val RegularDarkOptics =
    BackdropDarkOptics(
        face = RegularDarkFace,
        blurFill = BackdropBlurFill(radius = 8.dp, darken = .9f, normal = .5f),
    )

/**
 * The ramp a scroll edge starts from: full strength over the part of a bar that shows its own
 * content, spent below it.
 *
 * The `24.dp` plateau keeps the bar's own content at full strength. A small top app bar is `64.dp`
 * tall. Its controls occupy a centered `48.dp` row, and its title occupies a centered line about
 * `28.dp` high. All of this content stays within `18.dp` of the edge where scrolling content
 * passes. The `24.dp` of fade is the room the effects cover below the bar, about one control row,
 * which is where the content scrolling under it fades in.
 */
private val ScrollEdgeRamp: BackdropRamp =
    BackdropRamp(anchors = BackdropRampAnchors.offsets(plateau = 24.dp, fade = 24.dp))

private val ClearFace =
    BackdropFace(
        saturation = 1.06f,
        black = .125f,
        white = 1.08f,
        fill = Color.Transparent,
    )

internal fun glassTheme(
    diffusion: Float,
    panelNormalMix: Float = DefaultPanelNormalMix,
): M3xBackdropTheme {
    val lower = (diffusion * 2f).coerceAtMost(1f)
    val upper = (diffusion * 2f - 1f).coerceAtLeast(0f)
    val strength = .9f * (.75f + .25f * lower)
    val wide = .55f + .1f * lower
    val lightFace = RegularFace.copy(fill = Color.White.copy(alpha = .2f * lower + .3f * upper))
    val darkFace = RegularDarkFace.copy(fill = Color(.125f, .125f, .125f, .5f * upper))
    val lightFill = BackdropBlurFill(radius = 8.dp, lighten = strength, normal = diffusion)
    val darkFill = BackdropBlurFill(radius = 8.dp, darken = strength, normal = diffusion)
    fun M3xBackdropMaterial.adjust(rollOff: Float, normalMix: Float): M3xBackdropMaterial {
        val dark =
            RegularDarkOptics.copy(
                face = darkFace.copy(luminanceRollOff = rollOff),
                blurFill = darkFill,
            )
        return copy(
            style =
                style {
                    lens = { regularLens(normalMix) }
                    face = { lightFace }
                    blurFill = { lightFill }
                    darkOptics = { dark }
                },
        )
    }
    val panel = GlassMaterials.RegularMedium.adjust(wide, panelNormalMix)
    return M3xBackdropTheme(
        control = GlassMaterials.RegularSmall.adjust(.4f, 0f),
        panel = panel,
        largePanel = panel,
        floatingBarRollOff = wide,
    )
}
