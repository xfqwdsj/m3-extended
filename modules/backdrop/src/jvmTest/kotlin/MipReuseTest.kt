package top.ltfan.m3x.backdrop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas as BitmapCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import top.ltfan.m3x.backdrop.effects.mipOptics
import top.ltfan.m3x.backdrop.internal.matchesMipBase

class MipReuseTest {
    @Test
    fun comparisonIncludesTheLastPaddedTexelButExcludesOtherLevels() {
        val atlas = ImageBitmap(24, 18)
        val source = ImageBitmap(24, 12)
        val paint = Paint().apply { color = Color.Red }
        val canvas = BitmapCanvas(atlas)
        canvas.drawRect(0f, 12f, 24f, 18f, paint)
        assertTrue(atlas.matchesMipBase(source))
        canvas.drawRect(23f, 11f, 24f, 12f, paint)
        assertFalse(atlas.matchesMipBase(source))
    }

    @Test
    fun equalRecordingsReuseLevelsAndNewPixelsUpdateTheOutput() = runRenderTest {
        lateinit var renderer: BackdropRenderer
        setContent {
            val graphics = LocalGraphicsContext.current
            renderer = remember(graphics) { BackdropRenderer { graphics } }
            Canvas(Modifier.size(48.dp).testTag("mip-reuse")) {
                val graph =
                    BackdropRenderScope(this, Size(48f, 48f), RectangleShape, layoutDirection)
                val image = graph.image {
                    replace(graph.input)
                    mipOptics(
                        input = current,
                        blurRadius = 4f,
                        lens = BackdropLens.None,
                        blurFill = BackdropBlurFill.None,
                        edgeBleed = BackdropEdgeBleed.None,
                        face = BackdropFace.None,
                    )
                }
                graph.draw(image)
                renderer.resolve(graph, Rect(0f, 0f, 48f, 48f))
                assertTrue(renderer.extension.left > 0f)
                assertEquals(BackdropExtension.None, renderer.presentationExtension)
                fun render(color: Color) {
                    renderer.beginFrame()
                    renderer.draw(this) { bounds -> drawRect(color, bounds.topLeft, bounds.size) }
                }
                render(Color.Red)
                val builds = renderer.mipPyramidBuildCount
                render(Color.Red)
                assertEquals(builds, renderer.mipPyramidBuildCount)
                render(Color.Blue)
                assertEquals(builds + 1, renderer.mipPyramidBuildCount)
            }
        }
        val pixels = onNodeWithTag("mip-reuse").captureToImage().toPixelMap()
        assertTrue(pixels[24, 24].blue > .9f)
        runOnIdle { renderer.close() }
    }
}
