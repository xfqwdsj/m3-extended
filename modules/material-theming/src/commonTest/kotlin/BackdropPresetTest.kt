package top.ltfan.m3x.material.theming

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import top.ltfan.m3x.backdrop.BackdropBlur
import top.ltfan.m3x.backdrop.BackdropBlurFill
import top.ltfan.m3x.backdrop.BackdropDarkOptics
import top.ltfan.m3x.backdrop.BackdropDownsample
import top.ltfan.m3x.backdrop.BackdropEdgeBleed
import top.ltfan.m3x.backdrop.BackdropLens
import top.ltfan.m3x.backdrop.highlight.Highlight
import top.ltfan.m3x.backdrop.shadow.Shadow
import top.ltfan.m3x.material.MaterialSurfaceRole
import top.ltfan.m3x.material.backdrop.BackdropPresets
import top.ltfan.m3x.material.backdrop.theme.BackdropAdaptation
import top.ltfan.m3x.material.backdrop.theme.GlassMaterials
import top.ltfan.m3x.material.backdrop.theme.M3xBackdropMaterial
import top.ltfan.m3x.material.backdrop.theme.M3xBackdropTheme

class BackdropPresetTest {
    @Test
    fun panelRefractionIsIndependentOfDiffusionAndControlOptics() {
        val panels =
            listOf(
                MaterialSurfaceRole.Panel,
                MaterialSurfaceRole.Menu,
                MaterialSurfaceRole.LargePanel,
                MaterialSurfaceRole.InversePanel,
            )
        fun verify(theme: M3xBackdropTheme, expected: Float) {
            for (role in panels) {
                (val depthEffect, val normalMix) = theme.material(role).style.lens!!.invoke()
                assertEquals(expected, normalMix, role.toString())
                assertFalse(depthEffect)
            }
            assertEquals(0f, theme.control.style.lens!!.invoke().normalMix)
        }
        verify(M3xBackdropTheme(), .5f)
        for (d in listOf(0f, .25f, .5f, .75f, 1f)) {
            verify(BackdropPresets.liquidGlass(d), .5f)
            for (mix in listOf(0f, .3f, 1f)) {
                verify(BackdropPresets.liquidGlass(d, panelNormalMix = mix), mix)
            }
        }
        for (role in panels) {
            assertEquals(
                BackdropLens.None,
                BackdropPresets.MaterialBlur.material(role).style.lens!!.invoke(),
            )
        }
        for (mix in listOf(-.1f, 1.1f, Float.NaN)) {
            assertFailsWith<IllegalArgumentException> {
                BackdropPresets.liquidGlass(panelNormalMix = mix)
            }
        }
    }

    @Test
    fun diffusionChangesFillAndFaceWhileRetainingRegularRoles() {
        for (d in listOf(0f, .25f, .5f, .75f, 1f)) {
            val theme = BackdropPresets.liquidGlass(d)
            assertEquals(
                .012f,
                (theme.control.style.shadow!!.invoke() as Shadow.Config).alpha,
                .0001f,
            )
            assertEquals(.18f, (theme.panel.style.shadow!!.invoke() as Shadow.Config).alpha, .0001f)
            assertEquals(Color.Black.copy(alpha = .08f), theme.panel.dialogScrim!!(false))
            assertEquals(Color.Black.copy(alpha = .2f), theme.panel.dialogScrim!!(true))
            assertEquals(null, BackdropPresets.MaterialBlur.panel.dialogScrim)
            val weight = if (d < .5f) .675f + .45f * d else .9f
            assertEquals(theme.panel, theme.material(MaterialSurfaceRole.Menu))
            assertEquals(theme.panel, theme.material(MaterialSurfaceRole.LargePanel))
            assertEquals(.55f + .2f * minOf(d, .5f), theme.floatingBarRollOff, .0001f)
            for (material in listOf(theme.control, theme.panel, theme.inversePanel)) {
                val style = material.style
                assertEquals(5.dp, (style.blur!!.invoke() as BackdropBlur.Uniform).radius)
                assertEquals(BackdropLens.Profile.Regular, style.lens!!.invoke().profile)
                (val radius, val lighten, val normal) = style.blurFill!!.invoke()
                assertEquals(8.dp, radius)
                assertEquals(weight, lighten, .0001f)
                assertEquals(d, normal)
                (val face, val blurFill) = style.darkOptics!!.invoke()
                assertEquals(weight, blurFill.darken, .0001f)
                assertEquals(d, blurFill.normal)
                assertEquals(maxOf(0f, d - .5f), face.fill.alpha, .003f)
                assertEquals(
                    if (material == theme.control) .4f else theme.floatingBarRollOff,
                    face.luminanceRollOff,
                )
            }
        }
    }

    @Test
    fun defaultMaterialsAndPresetsKeepStableThemeContent() {
        assertEquals(BackdropAdaptation.Fixed, M3xBackdropMaterial().adaptation)
        assertFalse(M3xBackdropMaterial().adaptiveContentColor)
        val roles =
            listOf(
                MaterialSurfaceRole.Control,
                MaterialSurfaceRole.Panel,
                MaterialSurfaceRole.Menu,
                MaterialSurfaceRole.LargePanel,
                MaterialSurfaceRole.Surface,
                MaterialSurfaceRole.InversePanel,
                MaterialSurfaceRole.ScrollEdge,
            )
        listOf(
                BackdropPresets.liquidGlass(),
                BackdropPresets.liquidGlass(0f),
                BackdropPresets.MaterialBlur,
                M3xBackdropTheme(),
            )
            .forEach { theme ->
                roles.forEach { role ->
                    assertEquals(BackdropAdaptation.Fixed, theme.material(role).adaptation)
                    assertFalse(theme.material(role).adaptiveContentColor)
                }
            }
        val explicitAdaptation =
            M3xBackdropMaterial()
                .copy(
                    adaptation = BackdropAdaptation.Background,
                    adaptiveContentColor = true,
                )
        assertEquals(BackdropAdaptation.Background, explicitAdaptation.adaptation)
        assertTrue(explicitAdaptation.adaptiveContentColor)
        val themeWithAdaptivePanel = M3xBackdropTheme(panel = explicitAdaptation)
        assertEquals(BackdropAdaptation.Fixed, themeWithAdaptivePanel.inversePanel.adaptation)
        assertFalse(themeWithAdaptivePanel.inversePanel.adaptiveContentColor)
        assertEquals(0f, BackdropPresets.liquidGlass(0f).control.tintAlpha)
        assertEquals(0f, BackdropPresets.liquidGlass(0f).panel.tintAlpha)
        assertEquals(0f, BackdropPresets.liquidGlass(0f).control.dimmingAlpha)
        assertEquals(0f, BackdropPresets.liquidGlass(0f).panel.dimmingAlpha)
        assertFalse(BackdropPresets.liquidGlass(0f).control.adaptiveContentColor)
        assertFalse(BackdropPresets.liquidGlass().scrollEdge.interactiveLighting)
        assertTrue(BackdropPresets.liquidGlass().surface.interactiveLighting)
        listOf(
                BackdropPresets.liquidGlass(),
                BackdropPresets.liquidGlass(0f),
                BackdropPresets.MaterialBlur,
            )
            .forEach { preset ->
                assertEquals(0.8f, preset.inversePanel.tintAlpha)
                assertEquals(0.8f, preset.inversePanel.fallbackAlpha)
                assertEquals(BackdropAdaptation.Fixed, preset.inversePanel.adaptation)
                assertFalse(preset.inversePanel.adaptiveContentColor)
                assertEquals(
                    preset.inversePanel,
                    preset.material(MaterialSurfaceRole.InversePanel),
                )
            }
    }

    @Test
    fun menuAndDialogShareMediumGlassUntilOverridden() {
        val regular = BackdropPresets.liquidGlass()
        assertEquals(regular.panel, regular.material(MaterialSurfaceRole.Menu))
        val custom = regular.copy(menu = BackdropPresets.liquidGlass(0f).panel)
        assertEquals(
            BackdropPresets.liquidGlass(0f).panel,
            custom.material(MaterialSurfaceRole.Menu),
        )
        assertEquals(regular.panel, custom.material(MaterialSurfaceRole.Panel))
        assertFalse(regular.material(MaterialSurfaceRole.Panel).style.lens!!.invoke().depthEffect)
        assertEquals(regular.panel, regular.material(MaterialSurfaceRole.LargePanel))
        for (theme in listOf(BackdropPresets.liquidGlass(0f), BackdropPresets.MaterialBlur)) {
            assertEquals(theme.panel, theme.material(MaterialSurfaceRole.Menu))
            assertEquals(theme.panel, theme.material(MaterialSurfaceRole.LargePanel))
        }
    }

    @Test
    fun glassPresetsUseTheOpticalChainDirectly() {
        (val style, val tintAlpha) = BackdropPresets.liquidGlass().control
        assertEquals(
            BackdropBlur.Uniform(5.dp, downsample = BackdropDownsample.Adaptive),
            style.blur!!.invoke(),
        )
        assertEquals(BackdropLens.Profile.Regular, style.lens!!.invoke().profile)
        assertFalse(style.lens!!.invoke().depthEffect)
        assertFalse(BackdropPresets.liquidGlass().panel.style.lens!!.invoke().depthEffect)
        assertFalse(BackdropPresets.liquidGlass().inversePanel.style.lens!!.invoke().depthEffect)
        (val radius, val lighten, val normal) = style.blurFill!!.invoke()
        assertEquals(8.dp, radius)
        assertEquals(.9f, lighten)
        assertEquals(.5f, normal)
        assertEquals(BackdropEdgeBleed.None, style.edgeBleed!!.invoke())
        assertEquals(0f, tintAlpha)
        assertEquals(0f, BackdropPresets.liquidGlass().panel.tintAlpha)
        (val face, val blurFill, val edgeBleed) = style.darkOptics!!.invoke()
        assertEquals(1.3f, face.saturation)
        assertEquals(.125f, face.black)
        assertEquals(1.125f, face.white)
        assertEquals(.4f, face.luminanceRollOff)
        assertEquals(null, face.largeLuminanceRollOff)
        assertEquals(
            .65f,
            BackdropPresets.liquidGlass().panel.style.darkOptics!!.invoke().face.luminanceRollOff,
        )
        assertEquals(.9f, blurFill.darken)
        assertEquals(.5f, blurFill.normal)
        assertEquals(BackdropEdgeBleed.None, edgeBleed)
        assertTrue(style.highlight!!.invoke() is Highlight.KeyFill)

        val clear = GlassMaterials.Clear
        assertEquals(
            BackdropBlur.Uniform(.75.dp, downsample = BackdropDownsample.Adaptive),
            clear.style.blur!!.invoke(),
        )
        assertEquals(BackdropLens.Profile.Clear, clear.style.lens!!.invoke().profile)
        assertEquals(BackdropBlurFill.None, clear.style.blurFill!!.invoke())
        assertEquals(BackdropEdgeBleed.None, clear.style.edgeBleed!!.invoke())
        assertEquals(BackdropDarkOptics.None, clear.style.darkOptics!!.invoke())
        assertTrue((clear.style.highlight!!.invoke() as Highlight.KeyFill).clear)
    }
}
