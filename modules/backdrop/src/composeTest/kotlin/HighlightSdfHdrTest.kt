package top.ltfan.m3x.backdrop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.unit.IntRect
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import top.ltfan.m3x.backdrop.highlight.HighlightSdfField
import top.ltfan.m3x.backdrop.highlight.HighlightSdfLayout
import top.ltfan.m3x.backdrop.highlight.bakeHighlightCpuSdf
import top.ltfan.m3x.backdrop.highlight.bakeHighlightGpuSdf
import top.ltfan.m3x.backdrop.highlight.bindBevelSpecular
import top.ltfan.m3x.backdrop.highlight.bindHighlightLuminance
import top.ltfan.m3x.backdrop.highlight.physicalHighlightTileShader
import top.ltfan.m3x.backdrop.highlight.uploadHighlightSdf
import top.ltfan.m3x.backdrop.internal.BoundaryGeometry

internal class HighlightSdfHdrTest {
    @Test
    fun textureSamplePreservesRadianceInTheExistingF16ShaderHarness() = runBlocking {
        initializeTestGraphics()
        val geometry = BoundaryGeometry(Outline.Rectangle(Rect(0f, 0f, 40f, 32f)))
        val layout = HighlightSdfLayout(listOf(IntRect(0, 0, 40, 32)), 2, 8f)
        uploadHighlightSdf(layout, bakeHighlightCpuSdf(layout, geometry)).use {
            assertExtendedRange(geometry, it)
        }
        if (testHardwareHighlightSdf) {
            requireNotNull(bakeHighlightGpuSdf(layout, geometry)).use {
                assertExtendedRange(geometry, it)
            }
        }
    }

    @Test
    fun packedFieldsKeepProbeSamplesWithinTheirOwnTile() = runBlocking {
        initializeTestGraphics()
        val geometry = BoundaryGeometry(Outline.Rectangle(Rect(0f, 0f, 128f, 128f)))
        val outputs =
            listOf(IntRect(40, 0, 72, 8), IntRect(8, 24, 16, 32), IntRect(112, 24, 120, 32))
        val probes =
            listOf(
                0 to Offset(56f, 11f),
                0 to Offset(56f, 11.49f),
                1 to Offset(19f, 28f),
                1 to Offset(19.49f, 28f),
                1 to Offset(12f, 21f),
                1 to Offset(12f, 20.51f),
                2 to Offset(109f, 28f),
                2 to Offset(108.51f, 28f),
            )
        for (divisor in listOf(1, 2, 3, 4)) {
            val packed = HighlightSdfLayout(outputs, divisor, 100f)
            val reference = HighlightSdfLayout(listOf(IntRect(0, 0, 128, 128)), divisor, 100f)
            for (gpu in listOf(false, true)) {
                if (gpu && !testHardwareHighlightSdf) continue
                val field =
                    if (gpu) requireNotNull(bakeHighlightGpuSdf(packed, geometry))
                    else uploadHighlightSdf(packed, bakeHighlightCpuSdf(packed, geometry))
                val full =
                    if (gpu) requireNotNull(bakeHighlightGpuSdf(reference, geometry))
                    else uploadHighlightSdf(reference, bakeHighlightCpuSdf(reference, geometry))
                field.use {
                    full.use {
                        for ((index, point) in probes) {
                            val actual = sampleField(field, index, point)
                            val expected = sampleField(full, 0, point)
                            assertTrue(actual[3] > .99f, "divisor=$divisor gpu=$gpu point=$point")
                            for (channel in 0..3) {
                                assertTrue(
                                    abs(actual[channel] - expected[channel]) < .02f,
                                    "divisor=$divisor gpu=$gpu tile=$index point=$point channel=$channel actual=${actual[channel]} expected=${expected[channel]}",
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private fun sampleField(field: HighlightSdfField, index: Int, point: Offset): FloatArray {
        val shader =
            RuntimeShader(
                """
                uniform shader sdfField;
                uniform float4 sdfMap;
                uniform float2 point;
                half4 main(float2 coord) { return sdfField.eval(point * sdfMap.z + sdfMap.xy); }
                """,
            )
        shader.setFloatUniform("point", point.x, point.y)
        check(field.bind(shader, index, Offset.Zero, null) == null)
        return renderTestShader(shader, 1, 1)
    }

    private fun assertExtendedRange(geometry: BoundaryGeometry, field: HighlightSdfField) {
        val shader =
            RuntimeShader(
                physicalHighlightTileShader(
                    boundary = geometry,
                    lightCapacity = 1,
                    useSdf = true,
                    usesSdfValidityMask = field.usesValidityMask,
                    edgeSamples = 16,
                    interiorSamples = 8,
                ),
            )
        shader.setFloatUniform("origin", 0f, 0f)
        shader.setFloatUniform("tileBounds", 0f, 0f, 40f, 32f)
        shader.setFloatUniform("width", 8f)
        shader.setFloatUniform("height", 8f)
        shader.bindHighlightLuminance(4f)
        shader.setFloatUniform("maximumBandWidth", 8f)
        shader.setFloatUniform("constantWidthResponse", 1f)
        shader.setFloatUniform("diffuseGain", 1f)
        shader.bindBevelSpecular(0f, 1f)
        shader.setIntUniform("activeLightCount", 1)
        shader.setFloatUniform("lightDirections", floatArrayOf(0f, -1f))
        shader.setFloatUniform("lightColors", floatArrayOf(4f, 4f, 4f, 1f))
        check(field.bind(shader, 0, Offset.Zero, null) == null)
        val pixels = renderTestShader(shader, 40, 32, premultiplied = true)
        assertTrue(pixels[(1 * 40 + 20) * 4] > 1.5f)
        assertTrue(pixels[(16 * 40 + 20) * 4 + 3] < .01f)
    }
}

internal expect val testHardwareHighlightSdf: Boolean
