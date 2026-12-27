package top.ltfan.m3x.backdrop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import top.ltfan.m3x.backdrop.highlight.Highlight
import top.ltfan.m3x.backdrop.interaction.InteractionLighting
import top.ltfan.m3x.backdrop.shadow.InnerShadow
import top.ltfan.m3x.backdrop.shadow.Shadow

/**
 * Delayed appearance producers. Later assignments replace earlier ones. Null clears an explicit
 * override and restores use-position inheritance; None and neutral values disable processing.
 */
@BackdropRenderDsl
public interface BackdropStyleDsl {
    public var colorControls: (() -> BackdropColorControls)?
    public var blur: (() -> BackdropBlur)?
    public var vibrancy: (() -> Float)?
    public var lens: (() -> BackdropLens)?
    public var appearanceDark: (() -> Boolean)?
    public var optics: ((dark: Boolean) -> BackdropOptics)?
    public var fill: (() -> BackdropFill)?
    public var highlight: (() -> Highlight)?
    public var shadow: (() -> Shadow)?
    public var innerShadow: (() -> InnerShadow)?
    public var interactionLighting: (() -> InteractionLighting)?
    public var insets: (() -> BackdropInsets)?
}

/**
 * Immutable appearance overrides for a fixed-order styled surface. Construction and derivation only
 * copy producer references. Unspecified fields resolve at the receiving position. [optics] receives
 * [appearanceDark] and selects the surface color response, blur fill and edge transfer for uniform
 * blur. Reading a producer on a partial style uses [Default] for absent values. Use
 * [resolveAgainst] to read with a specific parent. Applying the style preserves inheritance.
 */
@Immutable
public class BackdropStyle
private constructor(
    internal val colorControlsOverride: (() -> BackdropColorControls)? = null,
    internal val blurOverride: (() -> BackdropBlur)? = null,
    internal val vibrancyOverride: (() -> Float)? = null,
    internal val lensOverride: (() -> BackdropLens)? = null,
    internal val appearanceDarkOverride: (() -> Boolean)? = null,
    internal val opticsOverride: ((dark: Boolean) -> BackdropOptics)? = null,
    internal val fillOverride: (() -> BackdropFill)? = null,
    internal val highlightOverride: (() -> Highlight)? = null,
    internal val shadowOverride: (() -> Shadow)? = null,
    internal val innerShadowOverride: (() -> InnerShadow)? = null,
    internal val interactionLightingOverride: (() -> InteractionLighting)? = null,
    internal val insetsOverride: (() -> BackdropInsets)? = null,
) {
    public val colorControls: () -> BackdropColorControls
        get() = colorControlsOverride ?: Default.colorControlsOverride!!

    public val blur: () -> BackdropBlur
        get() = blurOverride ?: Default.blurOverride!!

    public val vibrancy: () -> Float
        get() = vibrancyOverride ?: Default.vibrancyOverride!!

    public val lens: () -> BackdropLens
        get() = lensOverride ?: Default.lensOverride!!

    public val appearanceDark: () -> Boolean
        get() = appearanceDarkOverride ?: Default.appearanceDarkOverride!!

    public val optics: (dark: Boolean) -> BackdropOptics
        get() = opticsOverride ?: Default.opticsOverride!!

    public val fill: () -> BackdropFill
        get() = fillOverride ?: Default.fillOverride!!

    public val highlight: () -> Highlight
        get() = highlightOverride ?: Default.highlightOverride!!

    public val shadow: () -> Shadow
        get() = shadowOverride ?: Default.shadowOverride!!

    public val innerShadow: () -> InnerShadow
        get() = innerShadowOverride ?: Default.innerShadowOverride!!

    public val interactionLighting: () -> InteractionLighting
        get() = interactionLightingOverride ?: Default.interactionLightingOverride!!

    public val insets: () -> BackdropInsets
        get() = insetsOverride ?: Default.insetsOverride!!

    /** Derives an independent value; null clears an override rather than retaining a base link. */
    public operator fun invoke(block: BackdropStyleDsl.() -> Unit): BackdropStyle =
        Builder(this).apply(block).build(this)

    /** Resolves explicit overrides, then [parent], then the built-in defaults. */
    public fun resolveAgainst(parent: BackdropStyle = Default): BackdropStyle =
        over(parent).over(Default)

    internal fun over(parent: BackdropStyle): BackdropStyle {
        if (this === parent) return this
        if (this === Empty) return parent
        if (
            colorControlsOverride != null &&
                blurOverride != null &&
                vibrancyOverride != null &&
                lensOverride != null &&
                appearanceDarkOverride != null &&
                opticsOverride != null &&
                fillOverride != null &&
                highlightOverride != null &&
                shadowOverride != null &&
                innerShadowOverride != null &&
                interactionLightingOverride != null &&
                insetsOverride != null
        )
            return this
        return BackdropStyle(
                colorControlsOverride ?: parent.colorControlsOverride,
                blurOverride ?: parent.blurOverride,
                vibrancyOverride ?: parent.vibrancyOverride,
                lensOverride ?: parent.lensOverride,
                appearanceDarkOverride ?: parent.appearanceDarkOverride,
                opticsOverride ?: parent.opticsOverride,
                fillOverride ?: parent.fillOverride,
                highlightOverride ?: parent.highlightOverride,
                shadowOverride ?: parent.shadowOverride,
                innerShadowOverride ?: parent.innerShadowOverride,
                interactionLightingOverride ?: parent.interactionLightingOverride,
                insetsOverride ?: parent.insetsOverride,
            )
            .let { if (it == this) this else if (it == parent) parent else it }
    }

    override fun equals(other: Any?): Boolean =
        other is BackdropStyle &&
            colorControlsOverride == other.colorControlsOverride &&
            blurOverride == other.blurOverride &&
            vibrancyOverride == other.vibrancyOverride &&
            lensOverride == other.lensOverride &&
            appearanceDarkOverride == other.appearanceDarkOverride &&
            opticsOverride == other.opticsOverride &&
            fillOverride == other.fillOverride &&
            highlightOverride == other.highlightOverride &&
            shadowOverride == other.shadowOverride &&
            innerShadowOverride == other.innerShadowOverride &&
            interactionLightingOverride == other.interactionLightingOverride &&
            insetsOverride == other.insetsOverride

    override fun hashCode(): Int {
        var result = 1
        result = 31 * result + colorControlsOverride.hashCode()
        result = 31 * result + blurOverride.hashCode()
        result = 31 * result + vibrancyOverride.hashCode()
        result = 31 * result + lensOverride.hashCode()
        result = 31 * result + appearanceDarkOverride.hashCode()
        result = 31 * result + opticsOverride.hashCode()
        result = 31 * result + fillOverride.hashCode()
        result = 31 * result + highlightOverride.hashCode()
        result = 31 * result + shadowOverride.hashCode()
        result = 31 * result + innerShadowOverride.hashCode()
        result = 31 * result + interactionLightingOverride.hashCode()
        result = 31 * result + insetsOverride.hashCode()
        return result
    }

    public companion object {
        private val Empty = BackdropStyle()

        /** Creates overrides without reading theme defaults or executing producers. */
        public operator fun invoke(block: BackdropStyleDsl.() -> Unit): BackdropStyle = Empty(block)

        /** Complete defaults, suitable for explicitly resetting an inherited appearance. */
        @Stable
        public val Default: BackdropStyle =
            BackdropStyle(
                colorControlsOverride = { BackdropColorControls.None },
                blurOverride = { BackdropBlur.None },
                vibrancyOverride = { 1f },
                lensOverride = { BackdropLens.None },
                appearanceDarkOverride = { false },
                opticsOverride = { BackdropOptics.None },
                fillOverride = { BackdropFill.None },
                highlightOverride = { Highlight.Default },
                shadowOverride = { Shadow.Default },
                innerShadowOverride = { InnerShadow.None },
                interactionLightingOverride = { InteractionLighting.None },
                insetsOverride = { BackdropInsets.None },
            )

        /** Complete neutral processing, transparent fill, and disabled decorations. */
        @Stable
        public val NoEffects: BackdropStyle = Default {
            highlight = { Highlight.None }
            shadow = { Shadow.None }
        }
    }

    private class Builder(style: BackdropStyle) : BackdropStyleDsl {
        override var colorControls = style.colorControlsOverride
        override var blur = style.blurOverride
        override var vibrancy = style.vibrancyOverride
        override var lens = style.lensOverride
        override var appearanceDark = style.appearanceDarkOverride
        override var optics = style.opticsOverride
        override var fill = style.fillOverride
        override var highlight = style.highlightOverride
        override var shadow = style.shadowOverride
        override var innerShadow = style.innerShadowOverride
        override var interactionLighting = style.interactionLightingOverride
        override var insets = style.insetsOverride

        fun build(original: BackdropStyle): BackdropStyle {
            if (
                colorControls == original.colorControlsOverride &&
                    blur == original.blurOverride &&
                    vibrancy == original.vibrancyOverride &&
                    lens == original.lensOverride &&
                    appearanceDark == original.appearanceDarkOverride &&
                    optics == original.opticsOverride &&
                    fill == original.fillOverride &&
                    highlight == original.highlightOverride &&
                    shadow == original.shadowOverride &&
                    innerShadow == original.innerShadowOverride &&
                    interactionLighting == original.interactionLightingOverride &&
                    insets == original.insetsOverride
            )
                return original
            return BackdropStyle(
                colorControls,
                blur,
                vibrancy,
                lens,
                appearanceDark,
                optics,
                fill,
                highlight,
                shadow,
                innerShadow,
                interactionLighting,
                insets,
            )
        }
    }
}

public val LocalBackdropStyle: ProvidableCompositionLocal<BackdropStyle> = compositionLocalOf {
    BackdropStyle.Default
}

/** Merges explicit fields with the parent while retaining delayed producer references. */
@Composable
public fun ProvideBackdropStyle(style: BackdropStyle, content: @Composable () -> Unit) {
    val parent = LocalBackdropStyle.current
    CompositionLocalProvider(LocalBackdropStyle provides style.over(parent), content = content)
}

/** Resolves fields independently so explicitly configured fields never read the theme. */
internal class BackdropStyleResolver(
    private val explicit: BackdropStyle?,
    private val theme: () -> BackdropStyle,
) {
    fun colorControls(): BackdropColorControls =
        (explicit?.colorControlsOverride ?: theme().colorControls)()

    fun blur(): BackdropBlur = (explicit?.blurOverride ?: theme().blur)()

    fun vibrancy(): Float = (explicit?.vibrancyOverride ?: theme().vibrancy)()

    fun lens(): BackdropLens = (explicit?.lensOverride ?: theme().lens)()

    fun appearanceDark(): Boolean = (explicit?.appearanceDarkOverride ?: theme().appearanceDark)()

    fun optics(): BackdropOptics = (explicit?.opticsOverride ?: theme().optics)(appearanceDark())

    fun fill(): BackdropFill = (explicit?.fillOverride ?: theme().fill)()

    fun highlight(): Highlight = (explicit?.highlightOverride ?: theme().highlight)()

    fun shadow(): Shadow = (explicit?.shadowOverride ?: theme().shadow)()

    fun innerShadow(): InnerShadow = (explicit?.innerShadowOverride ?: theme().innerShadow)()

    fun interactionLighting(): InteractionLighting =
        (explicit?.interactionLightingOverride ?: theme().interactionLighting)()

    fun insets(): BackdropInsets = (explicit?.insetsOverride ?: theme().insets)()
}
