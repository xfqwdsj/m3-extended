package top.ltfan.m3x.material.backdrop

import androidx.compose.runtime.Stable
import androidx.compose.ui.unit.dp
import top.ltfan.m3x.backdrop.BackdropBlur
import top.ltfan.m3x.backdrop.BackdropBlurFill
import top.ltfan.m3x.backdrop.BackdropDarkOptics
import top.ltfan.m3x.backdrop.BackdropEdgeBleed
import top.ltfan.m3x.backdrop.BackdropFace
import top.ltfan.m3x.backdrop.BackdropLens
import top.ltfan.m3x.backdrop.highlight.Highlight
import top.ltfan.m3x.backdrop.shadow.Shadow
import top.ltfan.m3x.material.backdrop.theme.DefaultPanelNormalMix
import top.ltfan.m3x.material.backdrop.theme.M3xBackdropTheme
import top.ltfan.m3x.material.backdrop.theme.glassTheme

/** Material optical presets; Material colors, typography, and semantics remain configurable. */
public object BackdropPresets {
    private val baseline = M3xBackdropTheme()
    private val transparent = glassTheme(0f)

    /**
     * [diffusion] ranges from maximum transparency (0) to maximum tint (1). [panelNormalMix] steers
     * refraction on dialogs, menus, sheets, tooltips and snackbars from the boundary normal (0)
     * toward the aspect-corrected radial direction (1). Controls keep their boundary normals at
     * every setting.
     */
    public fun liquidGlass(
        diffusion: Float = .5f,
        panelNormalMix: Float = DefaultPanelNormalMix,
    ): M3xBackdropTheme {
        require(diffusion in 0f..1f)
        require(panelNormalMix in 0f..1f)
        if (panelNormalMix == DefaultPanelNormalMix) {
            if (diffusion == .5f) return baseline
            if (diffusion == 0f) return transparent
        }
        return glassTheme(diffusion, panelNormalMix)
    }

    /** Soft Material surfaces with blur, stable Material foregrounds, and quiet decoration. */
    @Stable
    public val MaterialBlur: M3xBackdropTheme =
        baseline.copy(
            menu = null,
            largePanel = null,
            control =
                baseline.control.copy(
                    style =
                        baseline.control.style {
                            blur = { BackdropBlur.Uniform(8.dp) }
                            vibrancy = { 1f }
                            lens = { BackdropLens.None }
                            blurFill = { BackdropBlurFill.None }
                            edgeBleed = { BackdropEdgeBleed.None }
                            face = { BackdropFace.None }
                            darkOptics = { BackdropDarkOptics.None }
                            highlight = { Highlight.None }
                            shadow = { Shadow(radius = 8.dp) }
                        },
                    tintAlpha = 0.6f,
                ),
            panel =
                baseline.panel.copy(
                    dialogScrim = null,
                    style =
                        baseline.panel.style {
                            vibrancy = { 1f }
                            lens = { BackdropLens.None }
                            blurFill = { BackdropBlurFill.None }
                            edgeBleed = { BackdropEdgeBleed.None }
                            face = { BackdropFace.None }
                            darkOptics = { BackdropDarkOptics.None }
                            highlight = { Highlight.None }
                            shadow = { Shadow.Default }
                        },
                    tintAlpha = 0.8f,
                ),
            inversePanel =
                baseline.inversePanel.copy(
                    style =
                        baseline.inversePanel.style {
                            vibrancy = { 1f }
                            lens = { BackdropLens.None }
                            blurFill = { BackdropBlurFill.None }
                            edgeBleed = { BackdropEdgeBleed.None }
                            face = { BackdropFace.None }
                            darkOptics = { BackdropDarkOptics.None }
                            highlight = { Highlight.None }
                            shadow = { Shadow.Default }
                        },
                ),
        )
}
