package top.ltfan.m3x.backdrop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue
import top.ltfan.m3x.backdrop.backdrops.rememberCanvasBackdrop
import top.ltfan.m3x.backdrop.highlight.Highlight
import top.ltfan.m3x.backdrop.highlight.HighlightLight
import top.ltfan.m3x.backdrop.highlight.HighlightPrecision
import top.ltfan.m3x.backdrop.highlight.HighlightProfile
import top.ltfan.m3x.backdrop.highlight.LocalHighlightPrecision
import top.ltfan.m3x.backdrop.highlight.highlight

class HighlightPrecisionRenderingTest {
    @Test
    fun updatedPrecisionRebuildsARecordedHighlight() = runRenderTest {
        val edgeSamples = mutableIntStateOf(1)
        val bevel =
            Highlight(
                width = .8.dp,
                height = .2.dp,
                profile = HighlightProfile.Smoothstep,
                lights = listOf(HighlightLight(ScreenAngle.Top, Color.White)),
                diffuseGain = 1f,
                specularGain = 0f,
            )
        setContent {
            val backdrop = rememberCanvasBackdrop { drawRect(Color.Black) }
            CompositionLocalProvider(
                LocalHighlightPrecision provides
                    HighlightPrecision(edgeSamples = edgeSamples.intValue),
            ) {
                Box(
                    Modifier.size(32.dp).background(Color.Black).testTag("surface").drawBackdrop(
                        backdrop,
                        { RectangleShape },
                    ) {
                        highlight(bevel)
                    },
                )
            }
        }

        fun sample(): Float {
            val pixels = onNodeWithTag("surface").captureToImage().toPixelMap()
            return pixels[pixels.width / 2, 0].red
        }

        val initial = sample()
        runOnIdle { edgeSamples.intValue = 16 }
        val refined = sample()
        assertTrue(abs(initial - refined) > .004f, "$initial vs $refined")
        runOnIdle { edgeSamples.intValue = 1 }
        val restored = sample()
        assertTrue(abs(initial - restored) < .004f, "$initial vs $restored")
    }

    @Test
    fun directRendererUsesItsConfiguredIntegrationSamples() = runRenderTest {
        val selectedSamples = mutableIntStateOf(1)
        val bevel =
            Highlight(
                width = .8.dp,
                height = .2.dp,
                profile = HighlightProfile.Smoothstep,
                lights = listOf(HighlightLight(ScreenAngle.Top, Color.White)),
                diffuseGain = 1f,
                specularGain = 0f,
            )
        setContent {
            val graphics = LocalGraphicsContext.current
            val samples = selectedSamples.intValue
            val renderer =
                remember(graphics, samples) {
                    BackdropRenderer(HighlightPrecision(edgeSamples = samples)) { graphics }
                }
            DisposableEffect(renderer) { onDispose { renderer.close() } }
            Canvas(Modifier.size(32.dp).testTag("direct-surface")) {
                val graph = BackdropRenderScope(this, size, RectangleShape, layoutDirection)
                graph.foreground { highlight(bevel) }
                drawRect(Color.Black)
                renderer.resolve(graph, Rect(0f, 0f, size.width, size.height))
                renderer.beginFrame()
                renderer.draw(this, image = graph.foregroundImage, source = {})
            }
        }
        fun sample(): Float {
            val pixels = onNodeWithTag("direct-surface").captureToImage().toPixelMap()
            return pixels[pixels.width / 2, 0].red
        }
        val initial = sample()
        runOnIdle { selectedSamples.intValue = 16 }
        val refined = sample()
        assertTrue(abs(initial - refined) > .004f, "$initial vs $refined")
    }
}
