package top.ltfan.m3x.backdrop

import kotlin.test.Test
import kotlin.test.assertEquals
import top.ltfan.math.AngleArc
import top.ltfan.math.CubicBezier
import top.ltfan.math.degrees

class HighlightAnglesShaderTest : PlatformGraphicsTest() {
    @Test
    fun angleProfileShaderMatchesCpuForAbsoluteAnglesCrossZeroAndMirroring() {
        val count = 1441
        val base = angleProfile {
            response(
                350.degrees,
                10.degrees,
                .2f,
                2f,
                CubicBezier.unit(.1f, .3f, .7f, .8f).asUnitCurve(),
            )
            response(40.degrees, 50.degrees, 0f)
            response(ScreenAngle.Top, ScreenAngle.Right, .4f, 1.2f)
        }
        val oneTurn = angleProfile { response(AngleArc(37.125.degrees, 360.degrees), .2f, .8f) }
        val twoTurns = angleProfile { response(AngleArc(37.125.degrees, (-720).degrees), .2f, .8f) }
        for (profile in
            listOf(base, base.rotated(37.25f.degrees), base.mirrored(), oneTurn, twoTurns)) {
            val shader =
                RuntimeShader(
                    """
                    ${backdropCurveShader()}
                    ${angleShader()}
                    ${angleProfileShader(profile.capacity)}
                    half4 main(float2 p) {
                      float angle = radians(floor(p.x) * 0.25);
                      float2 normal = float2(-cos(angle), -sin(angle));
                      float value = angleProfileValue(angleFromNormal(normal));
                      return half4(value, 0.0, 0.0, 1.0);
                    }
                    """
                        .trimIndent(),
                )
            profile.upload(shader)
            val pixels = renderTestShader(shader, count, 1)
            repeat(count) { index ->
                val angle = index * .25f
                assertEquals(
                    profile.evaluate(angle.degrees),
                    pixels[index * 4],
                    .003f,
                    "angle=$angle",
                )
            }
        }
    }
}
