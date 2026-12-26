package top.ltfan.m3x.backdrop

import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertTrue
import top.ltfan.m3x.backdrop.effects.RoundedRectGradientShaderFunctions

class RoundedRefractionGradientTest {
    @Test
    fun roundedCornerGradientIsContinuousAtSubpixelCoordinates() {
        val shader =
            RuntimeShader(
                RoundedRectGradientShaderFunctions +
                    """
                    half4 main(float2 coord) {
                      float2 p = coord.x < .5
                          ? float2(15.0001, 15.0)
                          : float2(14.9999, 15.0);
                      float2 gradient = gradSdRoundedRect(p - float2(16.0), float2(16.0), 15.0);
                      return half4(half2(gradient * .5 + .5), half(0.0), half(1.0));
                    }
                    """
                        .trimIndent(),
            )
        val pixels = renderTestShader(shader, 2, 1)
        val first = floatArrayOf(pixels[0], pixels[1])
        val second = floatArrayOf(pixels[4], pixels[5])
        val difference = hypot((first[0] - second[0]).toDouble(), (first[1] - second[1]).toDouble())
        assertTrue(
            difference < .01,
            "Subpixel positions across the corner diagonal must retain one gradient: $difference",
        )
    }

    @Test
    fun roundedCornerGradientSmoothsTheCompetingAxisBoundary() {
        val shader =
            RuntimeShader(
                RoundedRectGradientShaderFunctions +
                    """
                    half4 main(float2 coord) {
                      float2 gradient = gradSdRoundedRect(coord - float2(32.0), float2(32.0), 30.0);
                      return half4(half2(gradient * .5 + .5), half(0.0), half(1.0));
                    }
                    """
                        .trimIndent(),
            )
        val pixels = renderTestShader(shader, 64, 64)
        fun vector(x: Int): FloatArray =
            floatArrayOf(pixels[(32 * 64 + x) * 4], pixels[(32 * 64 + x) * 4 + 1])
        var maximum = 0f
        var at = 0
        for (x in 25..39) {
            val first = vector(x - 1)
            val second = vector(x)
            val difference =
                hypot((first[0] - second[0]).toDouble(), (first[1] - second[1]).toDouble())
                    .toFloat()
            if (difference > maximum) {
                maximum = difference
                at = x
            }
        }
        assertTrue(
            maximum < .85f,
            "Corner normal transition must be continuous: x=$at delta=$maximum",
        )
    }
}
