package top.ltfan.m3x.backdrop

import androidx.compose.ui.graphics.BlendMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import top.ltfan.m3x.backdrop.effects.BackdropShaderValue
import top.ltfan.m3x.backdrop.effects.backdropShader

class ShaderGraphTest {
    @Test
    fun valuesCannotCrossGraphBoundaries() {
        lateinit var foreign: BackdropShaderValue
        backdropShader { input.also { foreign = it } }
        assertFailsWith<IllegalArgumentException> { backdropShader { foreign } }
        assertFailsWith<IllegalArgumentException> { backdropShader { sample(foreign, "p") } }
        assertFailsWith<IllegalArgumentException> { backdropShader { blend(foreign, input) } }
        assertFailsWith<IllegalArgumentException> {
            backdropShader { blend(input, input, BlendMode.Hue) }
        }
    }

    @Test
    fun reachableValuesAreSharedPerCoordinate() {
        val program = backdropShader {
            stage(input, body = "unreachable")
            val a = stage(input, body = "return c0.bgra;")
            val b = sample(a, "p * 2.0")
            stage(a, a, b, body = "return (c0 + c1 + c2) / 3.0;")
        }
        assertFalse("unreachable" in program.source)
        assertFalse("backdropBlend" in program.source)
        assertTrue("m3xEval2(p * 2.0)" in program.source)
        assertEquals(2, Regex("float4 m3xValue2 =").findAll(program.source).count())
    }
}
