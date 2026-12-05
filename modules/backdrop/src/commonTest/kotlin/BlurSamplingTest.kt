package top.ltfan.m3x.backdrop

import androidx.compose.ui.geometry.Rect
import kotlin.test.Test
import kotlin.test.assertEquals
import top.ltfan.m3x.backdrop.effects.ProgressiveBlurCurveSolver
import top.ltfan.m3x.backdrop.effects.gaussianSupport
import top.ltfan.m3x.backdrop.effects.progressiveBlurCurveSolver
import top.ltfan.m3x.backdrop.effects.progressiveBlurKernelSupport
import top.ltfan.m3x.backdrop.effects.progressiveBlurRadiusLimit
import top.ltfan.m3x.backdrop.effects.progressiveBlurSampling
import top.ltfan.math.CubicBezier
import top.ltfan.math.UnitCurve

class BlurSamplingTest {
    @Test
    fun gaussianSupportUsesFiniteThreeSigmaKernel() {
        assertEquals(2f, gaussianSupport(0.01f))
        assertEquals(19f, gaussianSupport(10f))
        assertEquals(923f, gaussianSupport(532f))
    }

    @Test
    fun progressiveSamplingUsesTheLocalRampAndExpandsOnlyItsPassAxis() {
        val ramp = BackdropRamp(from = 0f, to = 1.5f, curve = UnitCurve.Linear)
        assertEquals(18f, progressiveBlurRadiusLimit(12f, ramp))
        val output = Rect(2f, 8f, 30f, 10f)
        assertEquals(
            Rect(2f, 6f, 30f, 12f),
            progressiveBlurSampling(
                    vertical = true,
                    verticalRamp = true,
                    radius = 12f,
                    ramp = ramp,
                    anchorStart = 0f,
                    anchorEnd = 100f,
                )
                .requiredInput(output),
        )
        assertEquals(
            Rect(0f, 8f, 32f, 10f),
            progressiveBlurSampling(
                    vertical = false,
                    verticalRamp = true,
                    radius = 12f,
                    ramp = ramp,
                    anchorStart = 0f,
                    anchorEnd = 100f,
                )
                .requiredInput(output),
        )
    }

    @Test
    fun progressiveSamplingCoversPairedAndUnpairedTapsAndCapsTheKernel() {
        assertEquals(1.5f, progressiveBlurKernelSupport(.1f))
        assertEquals(10f, progressiveBlurKernelSupport(10f))
        assertEquals(11.5f, progressiveBlurKernelSupport(10.00001f))
        assertEquals(149.5f, progressiveBlurKernelSupport(149f))
        assertEquals(150f, progressiveBlurKernelSupport(149.01f))
        assertEquals(150f, progressiveBlurKernelSupport(500f))
    }

    @Test
    fun specializationUsesOnlyTheCertifiedShaderControls() {
        val linearX = CubicBezier.unit(1f / 3f, .1f, 2f / 3f, .9f).asUnitCurve()
        val nearLinearX =
            linearX.bezier
                .copy(
                    control1 = linearX.bezier.control1.copy(x = linearX.bezier.control1.x + 1e-6),
                )
                .asUnitCurve()
        assertEquals(ProgressiveBlurCurveSolver.LinearX, linearX.progressiveBlurCurveSolver())
        assertEquals(
            ProgressiveBlurCurveSolver.DefaultX,
            DefaultBackdropCurve.progressiveBlurCurveSolver(),
        )
        assertEquals(ProgressiveBlurCurveSolver.General, nearLinearX.progressiveBlurCurveSolver())
        assertEquals(
            ProgressiveBlurCurveSolver.General,
            UnitCurve.Linear.progressiveBlurCurveSolver(),
        )
        assertEquals(
            ProgressiveBlurCurveSolver.General,
            CubicBezier.unit(1f, 0f, 0f, 1f).asUnitCurve().progressiveBlurCurveSolver(),
        )
    }

    @Test
    fun downsampledSamplingUsesTheKernelRadiusInTheRenderGrid() {
        val output = Rect(0f, 0f, 16f, 16f)
        val ramp = BackdropRamp(from = 1f, to = 1f)
        val sampling =
            progressiveBlurSampling(
                vertical = false,
                verticalRamp = true,
                radius = 500f,
                ramp = ramp,
                anchorStart = 0f,
                anchorEnd = 16f,
                gridScale = .25f,
            )
        assertEquals(Rect(-502f, 0f, 518f, 16f), sampling.requiredInput(output))
    }

    @Test
    fun zeroIntensityKeepsTheInputRegionUnchanged() {
        val ramp = BackdropRamp(from = 0f, to = 0f)
        val output = Rect(10f, 20f, 30f, 40f)
        val sampling =
            progressiveBlurSampling(
                vertical = true,
                verticalRamp = true,
                radius = 80f,
                ramp = ramp,
                anchorStart = 0f,
                anchorEnd = 100f,
            )
        assertEquals(output, sampling.requiredInput(output))
        assertEquals(0f, progressiveBlurKernelSupport(0f))
    }
}
