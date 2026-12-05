package top.ltfan.m3x.backdrop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import androidx.test.filters.SdkSuppress
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue
import top.ltfan.m3x.backdrop.backdrops.rememberCanvasBackdrop
import top.ltfan.m3x.backdrop.highlight.Highlight
import top.ltfan.m3x.backdrop.highlight.HighlightEnvironment
import top.ltfan.m3x.backdrop.highlight.HighlightLight
import top.ltfan.m3x.backdrop.highlight.HighlightSdfBackend
import top.ltfan.m3x.backdrop.highlight.HighlightSdfMode
import top.ltfan.m3x.backdrop.highlight.HighlightSdfSettings
import top.ltfan.m3x.backdrop.highlight.LocalHighlightSdfSettings
import top.ltfan.m3x.backdrop.highlight.highlight
import top.ltfan.m3x.backdrop.internal.setRuntimeShader

class EnvironmentHighlightHdrTest {
    @Test
    @SdkSuppress(minSdkVersion = 34)
    fun groupedContourRendersAfterSwitchingToAnSdf() = runRenderTest {
        val mode = mutableStateOf(HighlightSdfMode.Off)
        val shape = GenericShape { size, _ -> addOval(Rect(0f, 0f, size.width, size.height)) }
        setContent {
            val source = rememberCanvasBackdrop { drawRect(Color(0xFF607090)) }
            CompositionLocalProvider(
                LocalHighlightSdfSettings provides
                    HighlightSdfSettings(mode.value, HighlightSdfBackend.Cpu),
            ) {
                Box(
                    Modifier.size(240.dp, 160.dp).drawBackdrop(source, { shape }) {
                        replace(image {})
                        highlight(
                            Highlight.Default.copy(
                                width = 8.dp,
                                height = 8.dp,
                                diffuseGain = 1f,
                                lights = listOf(HighlightLight(ScreenAngle.Top, Color.White)),
                                maximumLuminanceGain = .8f,
                            ),
                        )
                    },
                )
            }
        }

        val contour = runOnIdle { captureRenderTestContentF16() }
        runOnIdle { mode.value = HighlightSdfMode.On }
        waitUntil(timeoutMillis = 5_000) {
            val frame = runOnIdle { captureRenderTestContentF16() }
            frame.indices.any { abs(frame[it] - contour[it]) > .001f }
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 34)
    fun reflectedEnvironmentRetainsColorAndCoverageOnAnF16Target() = runRenderTest {
        val sourceAlpha = mutableFloatStateOf(.5f)
        val contourSpread = mutableStateOf(0.dp)
        val size = 64
        val sourceShader =
            RuntimeShader(
                """
                uniform float opacity;
                half4 main(float2 p) { return half4(2.0, 0.3, 0.1, 1.0) * opacity; }
                """
                    .trimIndent(),
            )
        sourceShader.setFloatUniform("opacity", 1f)
        val direct = renderTestShader(sourceShader, 1, 1)
        assertTrue(direct[0] > 1.5f, "F16 target red=${direct[0]}")

        setContent {
            val source = rememberCanvasBackdrop {
                val paint = Paint()
                sourceShader.setFloatUniform("opacity", sourceAlpha.floatValue)
                paint.setRuntimeShader(sourceShader)
                drawContext.canvas.drawRect(samplingBounds, paint)
            }
            Box(
                Modifier.size(size.dp).drawBackdrop(source, { RectangleShape }) {
                    val environment = image { source() }
                    replace(image {})
                    highlight(
                        Highlight(
                            width = 8.dp,
                            height = 16.dp,
                            lights = emptyList(),
                            environmentGain = 1f,
                            reflectionDistance = 24.dp,
                            contourColorSpread = contourSpread.value,
                            environment = HighlightEnvironment.Plane,
                        ),
                        environment = environment,
                    )
                },
            )
        }

        val translucent = runOnIdle { captureRenderTestContentF16() }
        runOnIdle { sourceAlpha.floatValue = 1f }
        val opaque = runOnIdle { captureRenderTestContentF16() }

        val rim = (32 * size + 1) * 4
        val interior = (32 * size + 32) * 4
        assertTrue(
            translucent[rim] > translucent[rim + 1] && opaque[rim] > opaque[rim + 1],
            "Rim premultiplied RGBA: ${translucent.slice(rim..rim + 3)} to ${opaque.slice(rim..rim + 3)}",
        )
        assertTrue(opaque[rim + 3] > translucent[rim + 3])
        assertTrue(translucent[interior + 3] < .001f)

        runOnIdle { contourSpread.value = 4.dp }
        val spread = runOnIdle { captureRenderTestContentF16() }
        for (channel in 0..3) {
            assertTrue(abs(opaque[rim + channel] - spread[rim + channel]) < .01f)
        }
    }
}
