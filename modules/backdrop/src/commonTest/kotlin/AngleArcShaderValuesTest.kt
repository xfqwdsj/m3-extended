package top.ltfan.m3x.backdrop

import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals
import top.ltfan.math.AngleArc
import top.ltfan.math.degrees

class AngleArcShaderValuesTest {
    @Test
    fun shaderValuesUseRadiansAndPreserveOrder() {
        val values =
            linkedSetOf(
                    AngleArc(350.degrees, (-20).degrees),
                    AngleArc.Full,
                )
                .shaderValues()
        assertEquals(4, values.size)
        assertEquals(350.degrees.radians.toFloat(), values[0], .000001f)
        assertEquals((-20).degrees.radians.toFloat(), values[1], .000001f)
        assertEquals(0f, values[2], .000001f)
        assertEquals(360f * (PI / 180.0).toFloat(), values[3], .000001f)
    }
}
