package top.ltfan.m3x.demo

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.ltfan.m3x.backdrop.BackdropBlur
import top.ltfan.m3x.backdrop.BackdropLens
import top.ltfan.m3x.backdrop.BackdropRamp
import top.ltfan.m3x.backdrop.BackdropRampAnchors
import top.ltfan.m3x.backdrop.highlight.Highlight
import top.ltfan.m3x.backdrop.shadow.InnerShadow
import top.ltfan.m3x.backdrop.shadow.Shadow
import top.ltfan.m3x.compose.ui.accessibility.AccessibilityPreference
import top.ltfan.m3x.compose.ui.accessibility.AccessibilityPreferences
import top.ltfan.m3x.material.backdrop.BackdropPresets
import top.ltfan.m3x.material.backdrop.theme.BackdropAdaptation
import top.ltfan.m3x.material.backdrop.theme.M3xBackdropMaterial
import top.ltfan.m3x.material.backdrop.theme.M3xBackdropTheme

internal fun DemoPreferences.themeBackdrop(
    interactionHdr: Boolean = false,
): M3xBackdropTheme {
    val base =
        when (appearance.preset) {
            MaterialPreset.LiquidGlass -> BackdropPresets.liquidGlass(appearance.glassDiffusion)
            MaterialPreset.Blur -> BackdropPresets.MaterialBlur
        }
    val backdrop =
        if (effects == DemoPreferences.Effects() && !interactionHdr) base
        else
            base.copy(
                control =
                    base.control
                        .configuredGlass(effects)
                        .withBlur(
                            effects.customBlurRadii,
                            effects.controlBlurRadiusDp.dp,
                        )
                        .copy(
                            adaptiveContentColor =
                                effects.adaptation && effects.adaptiveContentColor,
                            adaptation =
                                if (effects.adaptation) BackdropAdaptation.Background
                                else BackdropAdaptation.Fixed,
                        ),
                panel = base.panel.configuredPanel(effects),
                menu = base.menu?.configuredPanel(effects),
                largePanel = base.largePanel?.configuredPanel(effects),
                inversePanel =
                    base.inversePanel
                        .configuredGlass(effects)
                        .withBlur(
                            effects.customBlurRadii,
                            effects.panelBlurRadiusDp.dp,
                        )
                        .copy(
                            adaptation = BackdropAdaptation.Fixed,
                            adaptiveContentColor = false,
                        ),
                lighting =
                    base.lighting.copy(
                        enabled = effects.interaction,
                        color =
                            if (interactionHdr)
                                demoHdrWhite(DemoBackdropDefaults.HDR_WHITE_INTENSITY)
                            else base.lighting.color,
                    ),
                scrollEdge =
                    base.scrollEdge.copy(
                        style =
                            base.scrollEdge.style {
                                blur = {
                                    BackdropBlur.Uniform(
                                        if (effects.customBlurRadii)
                                            effects.scrollEdgeBlurRadiusDp.dp
                                        else base.scrollEdge.style.blur!!.invoke().radius,
                                    )
                                }
                            },
                        ramp =
                            BackdropRamp(
                                anchors =
                                    BackdropRampAnchors.offsets(
                                        plateau = effects.scrollEdgePlateauDp.dp,
                                        fade = effects.scrollEdgeFadeDp.dp,
                                    ),
                            ),
                    ),
            )
    return backdrop
}

internal fun DemoPreferences.themeAccessibility(): AccessibilityPreferences =
    AccessibilityPreferences(
        reduceTransparency = accessibility.reduceTransparency.toLibraryPreference(),
        increaseContrast = accessibility.increaseContrast.toLibraryPreference(),
        reduceMotion = accessibility.reduceMotion.toLibraryPreference(),
    )

private fun AccessibilityMode.toLibraryPreference(): AccessibilityPreference =
    when (this) {
        AccessibilityMode.System -> AccessibilityPreference.System
        AccessibilityMode.Enabled -> AccessibilityPreference.Enabled
        AccessibilityMode.Disabled -> AccessibilityPreference.Disabled
    }

private fun M3xBackdropMaterial.withBlur(
    customBlur: Boolean,
    radius: Dp,
): M3xBackdropMaterial =
    copy(
        style =
            style {
                blur = {
                    val original = style.blur!!.invoke() as BackdropBlur.Uniform
                    if (customBlur) original.copy(radius = radius) else original
                }
            },
    )

private fun M3xBackdropMaterial.configuredGlass(
    settings: DemoPreferences.Effects,
): M3xBackdropMaterial =
    copy(
        style =
            style {
                if (!settings.vibrancy) {
                    vibrancy = { 1f }
                    face = { style.face!!.invoke().copy(saturation = 1f) }
                    darkOptics = {
                        val dark = style.darkOptics!!.invoke()
                        dark.copy(face = dark.face.copy(saturation = 1f))
                    }
                }
                if (!settings.lens) lens = { BackdropLens.None }
                if (!settings.highlight) highlight = { Highlight.None }
                else
                    when (settings.highlightType) {
                        DemoMaterialHighlightType.Auto -> Unit
                        DemoMaterialHighlightType.Basic -> highlight = { Highlight.Basic() }
                        DemoMaterialHighlightType.Contour -> highlight = { Highlight.Default }
                    }
                if (!settings.shadow) shadow = { Shadow.None }
                if (!settings.innerShadow) innerShadow = { InnerShadow.None }
            },
    )

private fun M3xBackdropMaterial.configuredPanel(
    effects: DemoPreferences.Effects,
): M3xBackdropMaterial =
    configuredGlass(effects)
        .withBlur(effects.customBlurRadii, effects.panelBlurRadiusDp.dp)
        .copy(
            adaptation =
                if (effects.adaptation) BackdropAdaptation.Background else BackdropAdaptation.Fixed,
            adaptiveContentColor = effects.adaptation && effects.adaptiveContentColor,
        )
