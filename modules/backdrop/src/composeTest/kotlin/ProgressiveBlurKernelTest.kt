package top.ltfan.m3x.backdrop

import androidx.compose.ui.geometry.Rect
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import top.ltfan.m3x.backdrop.effects.progressiveBlurCurveSolver
import top.ltfan.m3x.backdrop.effects.progressiveBlurRadiusLimit
import top.ltfan.m3x.backdrop.effects.progressiveBlurSampling
import top.ltfan.m3x.backdrop.effects.progressiveBlurShader
import top.ltfan.math.CubicBezier
import top.ltfan.math.UnitCurve

class ProgressiveBlurKernelTest : PlatformGraphicsTest() {
    @Test
    fun gaussianRecurrenceMatchesIndependentExponentialWeights() {
        val width = 17
        val height = 9
        for (vertical in listOf(false, true)) for (radius in
            listOf(.25f, 1f, 1.25f, 2f, 3.25f, 8f, 32f, 149f, 200f)) {
            // An analytic input isolates kernel arithmetic from native image interpolation kernels.
            val text =
                progressiveBlurShader(vertical)
                    .replace(
                        "uniform shader content;",
                        """
                    half4 sampleContent(float2 p) {
                        float value = 0.5 + 0.4 * cos(p.${if (vertical) "y" else "x"} * 0.628318530718);
                        return half4(value * 0.375, value * 0.1875, 0.0, 0.375);
                    }
                """
                            .trimIndent(),
                    )
                    .replace("content.eval(", "sampleContent(")
            val shader = RuntimeShader(text)
            shader.setFloatUniform("anchors", 0f, width.toFloat())
            shader.setFloatUniform("positionTransform", 1f, 0f)
            shader.setFloatUniform("blurRadius", radius)
            shader.setFloatUniform("radiusLimit", radius)
            shader.setFloatUniform("axis", 0f)
            shader.setFloatUniform("curve", UnitCurve.Linear.shaderControls())
            shader.setFloatUniform("intensities", 0f, 1f)
            val pixels = renderTestShader(shader, width, height)
            for (y in 0 until height) for (x in 0 until width) {
                val localRadius = radius * ((x + .5) / width)
                val position = if (vertical) y + .5 else x + .5
                val expected = reference(position, localRadius) * .375
                val offset = (y * width + x) * 4
                assertEquals(
                    expected.toFloat(),
                    pixels[offset],
                    .0015f,
                    "vertical=$vertical radius=$radius pixel=$x,$y",
                )
                assertEquals(.375f, pixels[offset + 3], .001f)
            }
        }
    }

    @Test
    fun samplingEnclosesTapCountsForShiftedAnchorsAndAllCurveSolvers() {
        val width = 512
        val inputs =
            listOf(
                UnitCurve.Linear,
                DefaultBackdropCurve,
                CubicBezier.unit(1f / 3f, 3f, 2f / 3f, -2f).asUnitCurve(),
                CubicBezier.unit(1f, 0f, 0f, 1f).asUnitCurve(),
            )
        for (curve in inputs) {
            val shader = tapCountShader(curve)
            for ((from, to) in listOf(.05f to 1.5f, 1.5f to .05f)) {
                shader.setFloatUniform("intensities", from, to)
                for (gridScale in listOf(1f, .25f)) for (radius in listOf(24f, 153f, 500f)) {
                    val gridRadius = radius * gridScale
                    val cap =
                        progressiveBlurRadiusLimit(gridRadius, BackdropRamp(from = from, to = to))
                    val ramp = BackdropRamp(from = from, to = to, curve = curve)
                    val anchorStart = 127.25f
                    val anchorEnd = width - 37.625f
                    shader.setFloatUniform("anchors", anchorStart, anchorEnd)
                    shader.setFloatUniform("positionTransform", 1f / gridScale, -64f)
                    shader.setFloatUniform("blurRadius", gridRadius)
                    shader.setFloatUniform("radiusLimit", cap)
                    val pixels = renderTestShader(shader, width, 1)
                    val sampling =
                        progressiveBlurSampling(
                            vertical = true,
                            verticalRamp = false,
                            radius = radius,
                            ramp = ramp,
                            anchorStart = anchorStart,
                            anchorEnd = anchorEnd,
                            gridScale = gridScale,
                        )
                    for (x in 0 until width) {
                        val position = (x + .5f) / gridScale - 64f
                        val taps = pixels[x * 4] * 256f
                        val output = Rect(position, 0f, position, 1f)
                        val required = sampling.requiredInput(output)
                        assertTrue(
                            -required.top * gridScale >= taps,
                            "curve=$curve from=$from radius=$radius grid=$gridScale x=$x taps=$taps support=${required.top}",
                        )
                    }
                }
            }
        }
    }

    @Test
    fun unshiftedAnchorsPreserveTapCountsAfterLayerTranslation() {
        val radius = 20.049536f
        val start = .00125f
        val end = 1.00125f
        val translation = 512f
        val shader = tapCountShader(UnitCurve.Linear)
        shader.setFloatUniform("anchors", start, end)
        shader.setFloatUniform("positionTransform", 1f, -translation)
        shader.setFloatUniform("intensities", 0f, 1f)
        shader.setFloatUniform("blurRadius", radius)
        shader.setFloatUniform("radiusLimit", radius)
        val pixels = renderTestShader(shader, translation.toInt() + 1, 1)
        val actualTaps = pixels[translation.toInt() * 4] * 256f
        val logicalTaps = ceil(radius * ((.5f - start) / (end - start)))
        val oldShiftedTaps =
            ceil(
                radius *
                    (((.5f + translation) - (start + translation)) /
                        ((end + translation) - (start + translation))),
            )
        assertEquals(11f, oldShiftedTaps)
        assertEquals(10f, logicalTaps)
        assertEquals(logicalTaps, actualTaps)

        shader.setFloatUniform("anchors", .499999f, .500001f)
        shader.setFloatUniform("positionTransform", 1f, 0f)
        val base = renderTestShader(shader, 1, 1)[0]
        shader.setFloatUniform("positionTransform", 1f, -translation)
        val shifted = renderTestShader(shader, translation.toInt() + 1, 1)[translation.toInt() * 4]
        assertEquals(base, shifted)
        assertTrue(shifted > 0f)
    }

    private fun tapCountShader(curve: UnitCurve): RuntimeShader {
        val text =
            progressiveBlurShader(true, curve.progressiveBlurCurveSolver())
                .replace("uniform shader content;", "")
                .replace("content.eval(", "sampleIdentity(")
                .replace(
                    "uniform vec2 anchors;",
                    """
                    uniform vec2 anchors;
                    vec4 sampleIdentity(vec2 p) { return vec4(0.0, 0.0, 0.0, 1.0); }
                    """
                        .trimIndent(),
                )
                .replace(
                    "return blur(coord, min(blurRadius * intensity, radiusLimit));",
                    "return vec4(min(ceil(min(blurRadius * intensity, radiusLimit)), maxRadius) / 256.0, 0.0, 0.0, 1.0);",
                )
        return RuntimeShader(text).apply {
            setFloatUniform("axis", 0f)
            setFloatUniform("curve", curve.shaderControls())
        }
    }

    private fun reference(position: Double, radius: Double): Double {
        fun sample(at: Double) = .5 + .4 * cos(at * PI / 5)
        if (radius <= 0) return sample(position)
        val sigma = max(radius / 2, .0001)
        fun weight(distance: Double) = exp(-distance * distance / (2 * sigma * sigma))
        val limit = ceil(radius)
        var total = sample(position)
        var norm = 1.0
        var tap = 1.0
        while (tap < 150 && tap < limit) {
            val a = weight(tap)
            val b = weight(tap + 1)
            val combined = a + b
            val offset = tap + b / combined
            total += combined * (sample(position - offset) + sample(position + offset))
            norm += 2 * combined
            tap += 2
        }
        if (limit < 150 && limit % 2 == 1.0) {
            val value = weight(limit)
            total += value * (sample(position - limit) + sample(position + limit))
            norm += 2 * value
        }
        return total / norm
    }
}
