package top.ltfan.m3x.backdrop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue
import top.ltfan.m3x.backdrop.backdrops.LayerBackdrop
import top.ltfan.m3x.backdrop.backdrops.layerBackdrop
import top.ltfan.m3x.backdrop.backdrops.rememberCanvasBackdrop
import top.ltfan.m3x.backdrop.backdrops.rememberLayerBackdrop
import top.ltfan.m3x.backdrop.effects.mipOptics

class MipOpticsCoordinatesTest {
    @Test
    fun paddedAtlasKeepsTheLowerRightSourceInPlace() = runRenderTest {
        if (!isRuntimeShaderSupported()) return@runRenderTest
        lateinit var output: LayerBackdrop
        setContent {
            output = rememberLayerBackdrop()
            val backdrop = rememberCanvasBackdrop {
                drawRect(Color.Red, samplingBounds.topLeft, samplingBounds.size)
                drawRect(Color.Blue, Offset(48f, 32f), Size(48f, 32f))
            }
            Box(
                Modifier.offset(7.dp, 11.dp).size(96.dp, 64.dp).layerBackdrop(output).drawBackdrop(
                    backdrop,
                    { RectangleShape },
                ) {
                    mipOptics(
                        input = current,
                        blurRadius = 0f,
                        lens = BackdropLens.None,
                        blurFill = BackdropBlurFill(2.5.dp, normal = 1f),
                        edgeBleed = BackdropEdgeBleed.None,
                        face = BackdropFace.None,
                    )
                },
            )
        }
        waitForIdle()
        val pixels = output.graphicsLayer.toImageBitmap().toPixelMap()
        assertTrue(pixels[72, 48].blue > .8f)
        assertTrue(pixels[24, 48].red > .8f)
        assertTrue(pixels[72, 16].red > .8f)
    }
}
