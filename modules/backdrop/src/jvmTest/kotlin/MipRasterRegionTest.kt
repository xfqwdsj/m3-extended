package top.ltfan.m3x.backdrop

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.IntRect
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import top.ltfan.m3x.backdrop.internal.renderRuntimeShaderImage

class MipRasterRegionTest {
    @Test
    fun croppedOutputRetainsAtlasCoordinatesAndSamplesOutsideTheTarget() {
        val source = ImageBitmap(16, 12)
        Canvas(source).drawRect(10f, 7f, 11f, 8f, Paint().apply { color = Color.Red })
        val shader =
            RuntimeShader(
                """
                uniform shader content;
                half4 main(float2 p) { return content.eval(p + float2(4, 2)); }
                """
                    .trimIndent(),
            )
        val image =
            renderRuntimeShaderImage(
                source,
                shader,
                "content",
                IntRect(6, 5, 9, 7),
                linearSampling = false,
            )
        assertEquals(3, image.width)
        assertEquals(2, image.height)
        val pixels = image.toPixelMap()
        assertTrue(pixels[0, 0].red > .99f)
        assertTrue(pixels[1, 0].alpha < .01f)
    }

    @Test
    fun downsampleUsesLinearInputAtTexelBoundaries() {
        val source = ImageBitmap(2, 1)
        Canvas(source).drawRect(0f, 0f, 1f, 1f, Paint().apply { color = Color.Red })
        val shader =
            RuntimeShader(
                """
                uniform shader content;
                half4 main(float2 p) { return content.eval(float2(p.x * 2, p.y)); }
                """
                    .trimIndent(),
            )
        val image =
            renderRuntimeShaderImage(
                source,
                shader,
                "content",
                IntRect(0, 0, 1, 1),
                linearSampling = true,
            )
        assertTrue(image.toPixelMap()[0, 0].alpha in 0.49f..0.51f)
    }
}
