package top.ltfan.m3x.backdrop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue
import top.ltfan.m3x.backdrop.backdrops.rememberCanvasBackdrop
import top.ltfan.m3x.backdrop.effects.mipOptics

class MipOpticsUniformUpdateTest {
    @Test
    fun faceUniformChangeReachesTheRenderedSurface() = runRenderTest {
        if (!isRuntimeShaderSupported()) return@runRenderTest
        var saturation by mutableFloatStateOf(1f)
        setContent {
            val backdrop = rememberCanvasBackdrop {
                drawRect(Color(0xFF2060C0), samplingBounds.topLeft, samplingBounds.size)
                drawRect(Color(0xFFD04020), Offset(24f, 16f), Size(48f, 32f))
            }
            Box(
                Modifier.size(96.dp, 64.dp).testTag("mip").drawBackdrop(
                    backdrop,
                    { RectangleShape },
                ) {
                    mipOptics(
                        input = current,
                        blurRadius = 4f,
                        lens = BackdropLens.None,
                        blurFill = BackdropBlurFill.None,
                        edgeBleed = BackdropEdgeBleed.None,
                        face = BackdropFace(saturation = saturation),
                    )
                },
            )
        }
        val before = onNodeWithTag("mip").captureToImage().toPixelMap()
        saturation = 3f
        waitForIdle()
        val after = onNodeWithTag("mip").captureToImage().toPixelMap()
        val beforePixel = before[before.width / 2, before.height / 2]
        val afterPixel = after[after.width / 2, after.height / 2]
        val delta =
            abs(beforePixel.red - afterPixel.red) +
                abs(beforePixel.green - afterPixel.green) +
                abs(beforePixel.blue - afterPixel.blue)
        assertTrue(
            delta > .01f,
            "Face saturation is a uniform-only change and must reach the surface: $beforePixel -> $afterPixel",
        )
    }
}
