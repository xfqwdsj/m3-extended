package top.ltfan.m3x.backdrop

import androidx.annotation.FloatRange
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.ltfan.m3x.backdrop.effects.blur
import top.ltfan.m3x.backdrop.effects.layeredBlurNode
import top.ltfan.m3x.backdrop.effects.progressiveBlur
import top.ltfan.m3x.backdrop.effects.progressiveBlurGeometry
import top.ltfan.m3x.backdrop.effects.validateProgressiveBlur
import top.ltfan.math.CubicBezier
import top.ltfan.math.UnitCurve

/**
 * Explicit blur algorithms. Algorithm selection and unsupported-platform policy belong to callers.
 */
@Immutable
public sealed interface BackdropBlur {
    @Immutable public data object None : BackdropBlur

    @Immutable
    public data class Uniform(
        public val radius: Dp,
        public val edgeTreatment: TileMode = Clamp,
        /** Source resolution for mip optics. Platform blur keeps its native sampling policy. */
        public val downsample: BackdropDownsample = BackdropDownsample.Full,
    ) : BackdropBlur {
        init {
            validateRadius(radius)
        }
    }

    /**
     * Uses a spatially varying blur shader.
     *
     * @property radius Sets the blur radius at unit ramp intensity.
     * @property edge Sets the direction of the ramp.
     * @property ramp Sets non-negative radius multipliers and a shader-compatible response.
     * @throws IllegalArgumentException if the radius or a ramp endpoint is negative or non-finite,
     *   the effective radius is non-finite, or the ramp curve is neither [UnitCurve.Linear] nor a
     *   response from [CubicBezier.asUnitCurve]
     */
    @Immutable
    public data class Progressive(
        public val radius: Dp,
        public val edge: BackdropEdge,
        public val ramp: BackdropRamp = BackdropRamp(),
    ) : BackdropBlur {
        init {
            validateRadius(radius)
            validateProgressiveBlur(radius.value, ramp)
            ramp.curve.requireShaderEvaluation()
        }
    }

    @Immutable
    public data class LayeredProgressive(
        public val radius: Dp,
        public val edge: BackdropEdge,
        public val ramp: BackdropRamp = BackdropRamp(),
        public val levels: Int = 8,
    ) : BackdropBlur {
        init {
            validateRadius(radius)
            validateProgressiveBlur(radius.value, ramp)
            require(levels >= 2) { "Layered progressive blur needs at least two levels" }
        }
    }
}

private fun validateRadius(radius: Dp) {
    require(radius.value.isFinite() && radius.value >= 0f) {
        "Blur radius must be finite and non-negative"
    }
}

/**
 * Brightness, contrast and saturation use the same units as the native color-controls operation.
 */
@Immutable
public data class BackdropColorControls(
    public val brightness: Float = 0f,
    public val contrast: Float = 1f,
    public val saturation: Float = 1f,
) {
    public companion object {
        public val None: BackdropColorControls = BackdropColorControls()
    }

    init {
        require(brightness.isFinite() && contrast.isFinite() && saturation.isFinite()) {
            "Color controls must be finite"
        }
    }
}

/** Resolves the luma/contrast and chroma response of the material face. */
@Immutable
public data class BackdropFace(
    public val saturation: Float = 1f,
    public val black: Float = 0f,
    public val white: Float = 1f,
    public val fill: Color = Color.Transparent,
    @param:FloatRange(from = 0.0) public val luminanceRollOff: Float = 0f,
    /** Roll-off reached once the receiving surface is larger than 128 dp on its limiting side. */
    @param:FloatRange(from = 0.0) public val largeLuminanceRollOff: Float? = null,
) {
    init {
        require(saturation.isFinite() && saturation >= 0f) {
            "Face saturation must be finite and non-negative"
        }
        require(black.isFinite() && white.isFinite()) { "Face luminance endpoints must be finite" }
        require(luminanceRollOff.isFinite() && luminanceRollOff >= 0f) {
            "Face luminance roll-off must be finite and non-negative"
        }
        require(largeLuminanceRollOff?.let { it.isFinite() && it >= 0f } != false) {
            "Large-size face luminance roll-off must be finite and non-negative"
        }
    }

    public companion object {
        public val None: BackdropFace = BackdropFace()
    }
}

/** Optical properties sampled together with a uniform blur and lens. */
@Immutable
public data class BackdropOptics(
    public val face: BackdropFace = BackdropFace.None,
    public val blurFill: BackdropBlurFill = BackdropBlurFill.None,
    public val edgeBleed: BackdropEdgeBleed = BackdropEdgeBleed.None,
) {
    public companion object {
        public val None: BackdropOptics = BackdropOptics()
    }
}

/**
 * Samples the original source at a larger radius and combines its lighten/darken extremes.
 *
 * [lighten] and [darken] share one min/max stage. [normal] then mixes the combined result toward
 * the fill sample. Unexpectedly large combined min/max weights are normalized.
 */
@Immutable
public data class BackdropBlurFill(
    public val radius: Dp,
    public val lighten: Float = 0f,
    public val darken: Float = 0f,
    public val normal: Float = 0f,
) {
    init {
        require(radius.value.isFinite() && radius.value >= 0f) {
            "Blur-fill radius must be finite and non-negative"
        }
        require(listOf(lighten, darken, normal).all { it.isFinite() && it in 0f..1f }) {
            "Blur-fill weights must be finite and within 0..1"
        }
    }

    public companion object {
        public val None: BackdropBlurFill = BackdropBlurFill(0.dp)
    }
}

/**
 * Samples the original source through the edge-bleed color and luminance response.
 *
 * [useDarkenBlending] selects the native luma weighting and also selects the dark Regular opacity
 * endpoint when [profile] is [Profile.Regular].
 */
@Immutable
public data class BackdropEdgeBleed(
    public val height: Dp,
    public val amount: Dp,
    public val blurRadius: Dp,
    @param:FloatRange(from = 0.0, to = 1.0) public val opacity: Float = 1f,
    public val face: BackdropFace = BackdropFace.None,
    public val useDarkenBlending: Boolean = true,
    public val profile: Profile = Profile.Custom,
) {
    public enum class Profile {
        /** Uses the explicitly supplied distances. */
        Custom,

        /** Resolves the measured Regular fractions from the receiving surface size. */
        Regular,
    }

    init {
        require(height.value.isFinite() && height.value >= 0f) {
            "Edge-bleed height must be finite and non-negative"
        }
        require(amount.value.isFinite()) { "Edge-bleed amount must be finite" }
        require(blurRadius.value.isFinite() && blurRadius.value >= 0f) {
            "Edge-bleed blur radius must be finite and non-negative"
        }
        require(opacity.isFinite() && opacity in 0f..1f) {
            "Edge-bleed opacity must be finite and within 0..1"
        }
    }

    public companion object {
        public val Regular: BackdropEdgeBleed =
            BackdropEdgeBleed(0.dp, 0.dp, 0.dp, profile = Profile.Regular)
        public val None: BackdropEdgeBleed = BackdropEdgeBleed(0.dp, 0.dp, 0.dp, opacity = 0f)
    }
}

/**
 * Lens distances use dp; supported shapes and platform behavior follow the pixel-based lens effect.
 *
 * @property refractionHeight Sets the thickness of the refraction band.
 * @property refractionAmount Sets the signed displacement. Negative values reverse its direction.
 * @property depthEffect Adds a unit center direction and can double displacement.
 * @property normalMix Blends the boundary direction toward the aspect-corrected radial direction
 *   before applying [depthEffect]. This blend preserves the original normal magnitude.
 * @property chromaticAberration Displaces color channels separately when enabled.
 * @property chromaticAberrationAmount Sets the maximum spectral displacement.
 * @property chromaticAberrationHeight Sets the inward depth of the spectral response.
 */
@Immutable
public data class BackdropLens(
    public val refractionHeight: Dp,
    public val refractionAmount: Dp,
    public val depthEffect: Boolean = false,
    public val chromaticAberration: Boolean = false,
    public val chromaticAberrationAmount: Dp = .1.dp,
    public val chromaticAberrationHeight: Dp = 20.dp,
    public val outerRefractionHeight: Dp = 0.dp,
    public val outerRefractionAmount: Dp = 0.dp,
    @param:FloatRange(from = 0.0, to = 1.0) public val refractionOpacity: Float = 0.6f,
    public val profile: Profile = Profile.Custom,
    @param:FloatRange(from = 0.0, to = 1.0) public val normalMix: Float = 0f,
) {
    public enum class Profile {
        /** Uses the explicitly supplied inner and outer distances. */
        Custom,

        /**
         * Resolves the measured Regular inner and outer rays from the receiving surface's limiting
         * side.
         */
        Regular,

        /** Resolves the measured Clear inner ray and disables the outer ray. */
        Clear,
    }

    init {
        require(normalMix in 0f..1f)
        require(refractionHeight.value.isFinite() && refractionHeight.value >= 0f) {
            "Refraction height must be finite and non-negative"
        }
        require(refractionAmount.value.isFinite()) { "Refraction amount must be finite" }
        require(
            chromaticAberrationAmount.value.isFinite() && chromaticAberrationAmount.value >= 0f,
        ) {
            "Chromatic aberration amount must be finite and non-negative"
        }
        require(
            chromaticAberrationHeight.value.isFinite() && chromaticAberrationHeight.value >= 0f,
        ) {
            "Chromatic aberration height must be finite and non-negative"
        }
        require(outerRefractionHeight.value.isFinite() && outerRefractionHeight.value >= 0f) {
            "Outer refraction height must be finite and non-negative"
        }
        require(outerRefractionAmount.value.isFinite()) { "Outer refraction amount must be finite" }
        require(refractionOpacity.isFinite() && refractionOpacity in 0f..1f) {
            "Refraction opacity must be finite and within 0..1"
        }
    }

    public companion object {
        public val Regular: BackdropLens = BackdropLens(0.dp, 0.dp, profile = Profile.Regular)
        public val Clear: BackdropLens = BackdropLens(0.dp, 0.dp, profile = Profile.Clear)
        public val None: BackdropLens = BackdropLens(0.dp, 0.dp)
    }
}

/** Applies one explicit algorithm to the current image. */
public fun BackdropImageScope.blur(config: BackdropBlur): Unit = blur { config }

/**
 * Observes parameters during effect resolution. Switching between layered and filter algorithms
 * changes graph structure and redeclares a modifier graph. Uniform and shader-progressive blur
 * share the filter structure. Independent renderer hosts redeclare when switching that structure;
 * parameter changes within it reuse effects and compatible renderer resources.
 */
public fun BackdropImageScope.blur(config: () -> BackdropBlur) {
    val layered = blurTopology(config)
    if (!layered.value) {
        effects {
            check(!layered.value) { "Blur topology changed without redeclaration" }
            filterBlur(config())
        }
    } else layeredBlur(config, layered)
}

internal fun blurTopology(config: () -> BackdropBlur): State<Boolean> =
    derivedStateOf(structuralEqualityPolicy()) { config() is LayeredProgressive }

internal fun BackdropEffectScope.filterBlur(value: BackdropBlur) {
    when (value) {
        None -> Unit
        is Uniform -> blur(value.radius.toPx(), value.edgeTreatment)
        is Progressive -> progressiveBlur(value.radius.toPx(), value.edge, value.ramp)
        is LayeredProgressive -> error("Layered blur requires an image declaration")
    }
}

internal fun BackdropImageScope.layeredBlur(config: () -> BackdropBlur, layered: State<Boolean>) {
    effects {
        check(layered.value) { "Blur topology changed without redeclaration" }
        (val radius, val edge, val ramp) = config() as BackdropBlur.LayeredProgressive
        if (radius.value > 0f && isRenderEffectSupported()) {
            progressiveBlurGeometry(size, layoutDirection, edge, ramp)?.let {
                cover(it.coverage)
            }
        }
    }
    val original = current
    replace(
        image {
            deferredPrimitive(listOf(original)) { geometry ->
                (val radiusDp = radius, val edge, val ramp, val levels) =
                    config() as BackdropBlur.LayeredProgressive
                val radius = with(geometry.density) { radiusDp.toPx() }
                val rampGeometry =
                    with(geometry.density) {
                        progressiveBlurGeometry(
                            geometry.size,
                            geometry.layoutDirection,
                            edge,
                            ramp,
                        )
                    }
                if (radius == 0f || !isRenderEffectSupported() || rampGeometry == null) {
                    RenderImageNode.Primitive(
                        IdentityBlur,
                        listOf(BackdropPrimitiveInput(original)),
                    )
                } else {
                    layeredBlurNode(original, radius, ramp, levels, rampGeometry)
                }
            }
        },
    )
}

private data object IdentityBlur : BackdropPrimitive<IdentityBlur> {
    override val compositingStrategy = CompositingStrategy.Auto

    override fun bounds(geometry: BackdropGeometry) = geometry.surfaceBounds

    override fun createRenderer(resources: BackdropRenderResources) =
        object : BackdropPrimitiveRenderer<IdentityBlur> {
            override fun draw(
                scope: DrawScope,
                primitive: IdentityBlur,
                context: BackdropPrimitiveDrawContext,
            ) {
                context.input(0).draw(scope)
            }

            override fun refresh() {}
        }
}
