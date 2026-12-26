package top.ltfan.m3x.backdrop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue
import top.ltfan.m3x.backdrop.backdrops.LayerBackdrop
import top.ltfan.m3x.backdrop.backdrops.layerBackdrop
import top.ltfan.m3x.backdrop.backdrops.rememberCanvasBackdrop
import top.ltfan.m3x.backdrop.backdrops.rememberLayerBackdrop
import top.ltfan.m3x.backdrop.effects.mipOptics

class MipOpticsDepthEffectTest {
    @Test
    fun fusedLensForwardsDepthEffectToTheRefractionDirection() = runRenderTest {
        if (!isRuntimeShaderSupported()) return@runRenderTest
        var depthEnabled by mutableStateOf(false)
        lateinit var output: LayerBackdrop
        setContent {
            output = rememberLayerBackdrop()
            val backdrop = rememberCanvasBackdrop {
                drawRect(Color.Black, samplingBounds.topLeft, samplingBounds.size)
                var x = 0
                while (x < size.width.toInt()) {
                    drawRect(
                        Color.White,
                        Offset(x.toFloat(), 0f),
                        Size(3f, size.height),
                    )
                    x += 8
                }
            }
            Box(
                Modifier.size(96.dp).layerBackdrop(output).drawBackdrop(
                    backdrop,
                    { CircleShape },
                ) {
                    mipOptics(
                        input = current,
                        blurRadius = 0f,
                        lens = BackdropLens(24.dp, 24.dp, depthEffect = depthEnabled),
                        blurFill = BackdropBlurFill(2.dp),
                        edgeBleed = BackdropEdgeBleed.None,
                        face = BackdropFace.None,
                    )
                },
            )
        }
        waitForIdle()
        val plain = output.graphicsLayer.toImageBitmap().toPixelMap()
        depthEnabled = true
        waitForIdle()
        val depth = output.graphicsLayer.toImageBitmap().toPixelMap()
        var maximum = 0f
        var changed = 0
        for (y in 0 until plain.height) {
            for (x in 0 until plain.width) {
                val a = plain[x, y]
                val b = depth[x, y]
                val difference = abs(a.red - b.red) + abs(a.green - b.green) + abs(a.blue - b.blue)
                if (difference > .02f) changed++
                if (difference > maximum) maximum = difference
            }
        }
        assertTrue(changed > 0, "depthEffect must reach the fused optical shader")
        assertTrue(maximum > .05f, "depthEffect must change refraction: max=$maximum")
    }

    @Test
    fun depthSamplesBeyondOneRefractionAmount() = runRenderTest {
        if (!isRuntimeShaderSupported()) return@runRenderTest
        lateinit var output: LayerBackdrop
        setContent {
            output = rememberLayerBackdrop()
            val backdrop = rememberCanvasBackdrop {
                drawRect(Color.Black, samplingBounds.topLeft, samplingBounds.size)
                drawRect(Color.White, Offset(-48f, 0f), Size(18f, 96f))
            }
            Box(
                Modifier.size(96.dp).layerBackdrop(output).drawBackdrop(backdrop, { CircleShape }) {
                    mipOptics(
                        input = current,
                        blurRadius = 0f,
                        lens = BackdropLens(24.dp, (-24).dp, depthEffect = true),
                        blurFill = BackdropBlurFill.None,
                        edgeBleed = BackdropEdgeBleed.None,
                        face = BackdropFace.None,
                    )
                },
            )
        }
        waitForIdle()
        val pixels = output.graphicsLayer.toImageBitmap().toPixelMap()
        assertTrue(
            pixels[0, 48].red > .8f,
            "Expected the outward ray to reach white, got ${pixels[0, 48]}",
        )
    }
}
