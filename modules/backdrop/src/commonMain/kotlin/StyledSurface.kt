package top.ltfan.m3x.backdrop

import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.isSpecified
import top.ltfan.m3x.backdrop.effects.BackdropGlassFinish
import top.ltfan.m3x.backdrop.effects.colorControls
import top.ltfan.m3x.backdrop.effects.lens
import top.ltfan.m3x.backdrop.effects.mipOptics
import top.ltfan.m3x.backdrop.effects.progressiveBlurGeometry
import top.ltfan.m3x.backdrop.effects.vibrancy
import top.ltfan.m3x.backdrop.highlight.Highlight
import top.ltfan.m3x.backdrop.highlight.highlightWithConfig
import top.ltfan.m3x.backdrop.interaction.InteractionLighting
import top.ltfan.m3x.backdrop.interaction.interactionLight
import top.ltfan.m3x.backdrop.shadow.Shadow
import top.ltfan.m3x.backdrop.shadow.innerShadow
import top.ltfan.m3x.backdrop.shadow.shadow

/**
 * Applies one fixed-order appearance to [input]. Unspecified fields inherit at this receiver. Color
 * controls, blur, vibrancy and lens precede surface clipping. Background contains shadow, processed
 * input, fill, interior light and highlight. Child content draws between the background and the
 * foreground inner shadow.
 *
 * A root may declare this once, without another surface or foreground owner. Use graph operations
 * for additional background drawing and [BackdropRenderScope.appendForeground] for later foreground
 * drawing.
 */
public fun BackdropRenderScope.styledSurface(
    style: BackdropStyle? = null,
    input: BackdropImage = current,
) {
    check(!styledSurfaceDeclared && !surfaceDeclared && foregroundImage == null) {
        "styledSurface requires sole ownership of the root surface and foreground"
    }
    checkImage(input)
    val appearance = BackdropStyleResolver(style, resolveStyle)
    val contour: () -> Highlight = appearance::highlight
    val outer = appearance.shadow()
    val inner = appearance.innerShadow()
    val lighting = appearance.interactionLighting()
    styleInsets = appearance::insets
    var completed = false
    val optics = image {
        replace(input)
        completed =
            styleEffects(appearance) {
                appearance.glassFinish(contour, outer, lighting)
            }
    }
    if (completed) replace(optics)
    else {
        val material = image {
            replace(optics)
            clipSurface()
        }
        group {
            shadow(outer)
            draw(material)
            paintFill(appearance::fill)
            if (lighting is InteractionLighting.Config) interactionLight(lighting)
            highlightWithConfig(contour, input)
        }
    }
    styledForeground {
        innerShadow(inner)
    }
}

internal fun BackdropStyleResolver.glassFinish(
    contour: () -> Highlight,
    outer: Shadow,
    lighting: InteractionLighting,
): BackdropGlassFinish? {
    (val brush, val alpha1 = alpha, val ramp) = fill()
    if (ramp != null || (brush != null && brush !is SolidColor)) return null
    val color = brush?.value ?: Color.Transparent
    if (!color.isSpecified || !insets().isZero || colorControls() != BackdropColorControls.None)
        return null
    val highlight = contour()
    if (highlight !== Highlight.None && highlight !is Highlight.KeyFill) return null
    val alpha = alpha1 ?: 1f
    requireAlpha(alpha)
    return BackdropGlassFinish(
        color.copy(alpha = color.alpha * alpha),
        lighting = lighting,
        highlight = highlight as? Highlight.KeyFill,
        shadow = outer,
    )
}

internal fun BackdropImageScope.styleEffects(
    style: BackdropStyleResolver,
    fill: (() -> BackdropFill)? = style::fill,
    finish: (() -> BackdropGlassFinish?)? = null,
): Boolean {
    val original = current
    val blur = style::blur
    val layered = blurTopology(blur)
    val ramp = fill?.let(::fillRamp)
    val boundaries = boundaryGeometryCache
    val optics =
        derivedStateOf(structuralEqualityPolicy()) {
            val dark = style.appearanceDark()
            (val face, val blurFill, val edgeBleed) =
                if (dark) style.darkOptics() else BackdropDarkOptics.None
            ResolvedMipOptics(
                blurFill = blurFill.takeUnless { it == BackdropBlurFill.None } ?: style.blurFill(),
                edgeBleed =
                    edgeBleed.takeUnless { it == BackdropEdgeBleed.None } ?: style.edgeBleed(),
                face = face.takeUnless { it == BackdropFace.None } ?: style.face(),
            )
        }
    val usesFusedOptics =
        derivedStateOf(structuralEqualityPolicy()) {
            val configured = blur()
            (val blurFill, val edgeBleed, val face) = optics.value
            isRuntimeShaderSupported() &&
                configured is BackdropBlur.Uniform &&
                (face != BackdropFace.None ||
                    blurFill != BackdropBlurFill.None ||
                    edgeBleed != BackdropEdgeBleed.None)
        }
    if (!layered.value && usesFusedOptics.value) {
        (val radius, val edgeTreatment, val downsample) = blur() as BackdropBlur.Uniform
        (val blurFill, val edgeBleed, val face) = optics.value
        val completion = finish?.invoke()
        if (completion == null) effects { colorControls(style.colorControls()) }
        mipOptics(
            input = original,
            blurRadius = radius.value * density.density,
            edgeTreatment = edgeTreatment,
            downsample = downsample,
            lens = style.lens(),
            blurFill = blurFill,
            edgeBleed = edgeBleed,
            face = face,
            finish = completion,
        )
        if (completion == null) effects { fillCoverage(ramp) }
        return completion != null
    }
    if (layered.value) {
        effects { colorControls(style.colorControls()) }
        layeredBlur(blur, layered)
        effects {
            vibrancy(style.vibrancy())
            lens(style.lens(), boundaries)
            fillCoverage(ramp)
        }
    } else
        effects {
            check(!layered.value) { "Blur topology changed without redeclaration" }
            colorControls(style.colorControls())
            filterBlur(blur())
            vibrancy(style.vibrancy())
            lens(style.lens(), boundaries)
            fillCoverage(ramp)
        }
    return false
}

private data class ResolvedMipOptics(
    val blurFill: BackdropBlurFill,
    val edgeBleed: BackdropEdgeBleed,
    val face: BackdropFace,
)

/** Appends a delayed fill in surface coordinates; ramp coverage remains independent of blur. */
public fun BackdropImageScope.fill(config: () -> BackdropFill) {
    fillCoverage(config)
    paintFill(config)
}

internal fun BackdropImageScope.paintFill(config: () -> BackdropFill) {
    val cache = BackdropFillRampCache()
    paintSurface(Auto) { room -> drawStyledFill(config(), room, cache) }
}

public fun BackdropImageScope.fill(config: BackdropFill): Unit = fill { config }

internal fun DrawScope.drawStyledFill(
    value: BackdropFill,
    room: BackdropRoom,
    cache: BackdropFillRampCache,
) {
    val brush = value.brush ?: return
    val alpha = value.alpha ?: 1f
    requireAlpha(alpha)
    val origin = room.extension.originInNode
    val domain = room.drawingSize
    val ramp = value.ramp
    if (ramp == null) drawRect(brush, origin, domain, alpha = alpha)
    else
        translate(origin.x, origin.y) {
            val side = value.edge.side(layoutDirection)
            val leading = if (side.isVertical) room.extension.top else room.extension.left
            drawBackdropFill(
                true,
                brush,
                ramp,
                domain,
                cache,
                value.edge,
                room.size,
                leading,
                alpha,
            )
        }
}

/** Observe ramp geometry separately from animated brush and opacity. */
private fun fillRamp(config: () -> BackdropFill): State<Pair<BackdropRamp?, BackdropEdge>> =
    derivedStateOf(structuralEqualityPolicy()) {
        config().let { (val ramp, val edge) -> ramp to edge }
    }

internal fun BackdropImageScope.fillCoverage(config: () -> BackdropFill) {
    val ramp = fillRamp(config)
    effects { fillCoverage(ramp) }
}

private fun BackdropEffectScope.fillCoverage(ramp: State<Pair<BackdropRamp?, BackdropEdge>>?) {
    val [value, edge] = ramp?.value ?: return
    if (value != null)
        progressiveBlurGeometry(size, layoutDirection, edge, value)?.let { cover(it.coverage) }
}
