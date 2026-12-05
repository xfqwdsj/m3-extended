package top.ltfan.m3x.backdrop

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Outline
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue
import top.ltfan.m3x.backdrop.highlight.HighlightProfile
import top.ltfan.m3x.backdrop.highlight.derivative
import top.ltfan.m3x.backdrop.highlight.physicalHighlightTileShader
import top.ltfan.m3x.backdrop.internal.BoundaryGeometry
import top.ltfan.m3x.backdrop.internal.bindBoundary

class HighlightProfileShaderTest : PlatformGraphicsTest() {
    @Test
    fun defaultProfileSlopeMatchesCpuAcrossTheBevel() {
        val sampleCount = 1024
        val bounds = Rect(0f, 0f, sampleCount.toFloat(), 1f)
        val boundary = BoundaryGeometry(Outline.Rectangle(bounds))
        val source =
            physicalHighlightTileShader(
                    boundary,
                    smoothstepProfile = false,
                    defaultProfileAbscissas = true,
                )
                .replace(
                    "return shadeAt(coord);",
                    "return half4(profileSlope(coord.x / $sampleCount.0), 0.0, 0.0, 1.0);",
                )
        val shader = RuntimeShader(source)
        boundary.bindBoundary(shader, capacity = 0, groupSize = 0)
        shader.setFloatUniform("tileBounds", bounds.left, bounds.top, bounds.right, bounds.bottom)
        val profile = HighlightProfile.Default as HighlightProfile.Curve
        shader.setFloatUniform("profileCurve", profile.controls)
        val pixels = renderTestShader(shader, sampleCount, 1)
        for (index in 0 until sampleCount) {
            val depth = (index + .5f) / sampleCount
            val expected = profile.derivative(depth)
            val actual = pixels[index * 4]
            assertTrue(
                abs(actual - expected) < .0025f,
                "depth=$depth expected=$expected actual=$actual",
            )
        }
    }
}
