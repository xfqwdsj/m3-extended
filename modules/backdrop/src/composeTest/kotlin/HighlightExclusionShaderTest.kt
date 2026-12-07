package top.ltfan.m3x.backdrop

import androidx.compose.ui.geometry.Offset
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import top.ltfan.m3x.backdrop.highlight.exclusionWeight
import top.ltfan.m3x.backdrop.highlight.highlightExclusionShader
import top.ltfan.math.AngleArc
import top.ltfan.math.degrees

class HighlightExclusionShaderTest : PlatformGraphicsTest() {
    @Test
    fun cardinalNormalsUsePhysicalClockwiseAngles() {
        val shader =
            RuntimeShader(
                """
                $AngleShader
                ${highlightExclusionShader(2)}
                half4 main(float2 p) {
                    float2 normal = p.x < 1.0 ? float2(-1.0, 0.0) :
                        (p.x < 2.0 ? float2(0.0, -1.0) :
                        (p.x < 3.0 ? float2(1.0, 0.0) : float2(0.0, 1.0)));
                    return half4(exclusionWeight(normal), 0.0, 0.0, 1.0);
                }
                """
                    .trimIndent(),
            )
        shader.setFloatUniform(
            "exclusions",
            setOf(
                    AngleArc.positiveBetween(ScreenAngle.Bottom, ScreenAngle.Bottom),
                    AngleArc.positiveBetween(ScreenAngle.Top, ScreenAngle.Right),
                )
                .shaderValues(),
        )
        val pixels = renderTestShader(shader, 4, 1)
        for ((index, expected) in listOf(1f, 0f, 0f, 0f).withIndex()) {
            assertEquals(expected, pixels[index * 4], .001f, "Cardinal $index")
        }
    }

    @Test
    fun absoluteRangesMatchCpuAcrossSeamsAndEndpoints() {
        val ranges =
            linkedSetOf(
                AngleArc.positiveBetween(ScreenAngle.Left, ScreenAngle.Left),
                AngleArc.positiveBetween(350.degrees, 10.degrees),
                AngleArc.positiveBetween(ScreenAngle.Top, ScreenAngle.Right),
            )
        val shader =
            RuntimeShader(
                """
                $AngleShader
                ${highlightExclusionShader(ranges.size)}
                half4 main(float2 p) {
                    float angle = floor(p.x) * 0.1 * 0.0174532925199433;
                    float2 normal = float2(-cos(angle), -sin(angle));
                    return half4(exclusionWeight(normal), 0.0, 0.0, 1.0);
                }
                """
                    .trimIndent(),
            )
        shader.setFloatUniform("exclusions", ranges.shaderValues())
        val pixels = renderTestShader(shader, 3600, 1)
        for (index in 0 until 3600) {
            val radians = index * .1f * (PI / 180.0).toFloat()
            val normal = Offset(-cos(radians), -sin(radians))
            val expected = exclusionWeight(normal, ranges)
            assertEquals(expected, pixels[index * 4], .001f, "index=$index")
        }
    }
}
