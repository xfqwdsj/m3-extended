package top.ltfan.m3x.backdrop

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.structuralEqualityPolicy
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

/**
 * Lens distances use dp; supported shapes and platform behavior follow the pixel-based lens effect.
 *
 * @property refractionHeight Sets the thickness of the refraction band.
 * @property refractionAmount Sets the signed displacement. Negative values reverse its direction.
 * @property depthEffect Includes a center-relative component when enabled.
 * @property chromaticAberration Displaces color channels separately when enabled.
 */
@Immutable
public data class BackdropLens(
    public val refractionHeight: Dp,
    public val refractionAmount: Dp,
    public val depthEffect: Boolean = false,
    public val chromaticAberration: Boolean = false,
) {
    init {
        require(refractionHeight.value.isFinite() && refractionHeight.value >= 0f) {
            "Refraction height must be finite and non-negative"
        }
        require(refractionAmount.value.isFinite()) { "Refraction amount must be finite" }
    }

    public companion object {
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
        val value = config() as BackdropBlur.LayeredProgressive
        if (value.radius.value > 0f && isRenderEffectSupported()) {
            progressiveBlurGeometry(size, layoutDirection, value.edge, value.ramp)?.let {
                cover(it.coverage)
            }
        }
    }
    val original = current
    replace(
        image {
            deferredPrimitive(listOf(original)) { geometry ->
                val value = config() as BackdropBlur.LayeredProgressive
                val radius = with(geometry.density) { value.radius.toPx() }
                val rampGeometry =
                    with(geometry.density) {
                        progressiveBlurGeometry(
                            geometry.size,
                            geometry.layoutDirection,
                            value.edge,
                            value.ramp,
                        )
                    }
                if (radius == 0f || !isRenderEffectSupported() || rampGeometry == null) {
                    RenderImageNode.Primitive(
                        IdentityBlur,
                        listOf(BackdropPrimitiveInput(original)),
                    )
                } else {
                    layeredBlurNode(original, radius, value.ramp, value.levels, rampGeometry)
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
