package top.ltfan.m3x.backdrop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import top.ltfan.m3x.backdrop.effects.BackdropGlassFinish
import top.ltfan.m3x.backdrop.effects.mipOptics

class StackSamplingTest {
    @Test
    fun resizingAndRemovingAnIndependentLowerLayerUpdatesThePanel() = runRenderTest {
        if (!isRuntimeShaderSupported()) return@runRenderTest
        val color = mutableStateOf(Color.Red)
        val show = mutableStateOf(true)
        val tall = mutableStateOf(false)
        val shape = GenericShape { size, _ -> addOval(Rect(Offset.Zero, size)) }
        lateinit var page: BackdropLayerHandle
        lateinit var lower: BackdropLayerHandle
        setContent {
            page = rememberBackdropLayer()
            lower = rememberStackedBackdropLayer(listOf(page))
            val upper =
                rememberStackedBackdropLayer(if (show.value) listOf(page, lower) else listOf(page))
            Box(Modifier.size(112.dp)) {
                Box(Modifier.size(112.dp).captureBackdrop(page).background(Color.Green))
                if (show.value) {
                    Canvas(Modifier.size(112.dp).captureStackBackdrop(lower).graphicsLayer {}) {
                        drawRect(color.value)
                    }
                }
                Box(
                    Modifier.size(80.dp, if (tall.value) 88.dp else 80.dp)
                        .testTag("panel")
                        .drawBackdrop(upper.backdrop, { shape }) {
                            mipOptics(
                                current,
                                4f,
                                lens = BackdropLens.None,
                                blurFill = BackdropBlurFill.None,
                                edgeBleed = BackdropEdgeBleed.None,
                                face = BackdropFace.None,
                                finish = BackdropGlassFinish(),
                            )
                        },
                )
            }
        }
        fun verify(expected: Color) {
            val pixels = onNodeWithTag("panel").captureToImage().toPixelMap()
            val c = pixels[pixels.width / 2, pixels.height / 2]
            assertEquals(expected.red, c.red, .04f)
            assertEquals(expected.blue, c.blue, .04f)
            assertEquals(expected.green, c.green, .04f)
        }
        verify(Color.Red)
        runOnIdle {
            assertTrue(lower.isSampling)
            tall.value = true
            color.value = Color.Blue
        }
        waitForIdle()
        verify(Color.Blue)
        runOnIdle { show.value = false }
        waitForIdle()
        verify(Color.Green)
    }
}
