package top.ltfan.m3x.backdrop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.jetbrains.skia.PictureRecorder
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import org.jetbrains.skia.impl.use
import top.ltfan.m3x.backdrop.effects.MipTile
import top.ltfan.m3x.backdrop.internal.RecordedMipAtlas
import top.ltfan.m3x.backdrop.internal.mipReplay

class MipReplayTest {
    @Test
    fun rasterDestinationsKeepBitmapSampling() {
        Surface.makeRasterN32Premul(8, 8).use {
            assertNull(it.canvas.asComposeCanvas().mipReplay(deferred = true))
        }
    }

    @Test
    fun pictureReplayFiltersBeforeApplyingTheFinalShader() = runRenderTest {
        val recorder = PictureRecorder()
        val replay = recorder.use {
            val target = it.beginRecording(Rect.makeWH(64f, 32f)).asComposeCanvas()
            assertNull(target.mipReplay(deferred = false))
            assertNotNull(target.mipReplay(deferred = true))
        }
        val reduce =
            RuntimeShader(
                """
                uniform shader content;
                half4 main(float2 p) { return content.eval(p * 2.0); }
                """
                    .trimIndent(),
            )
        val present =
            RuntimeShader(
                """
                uniform shader content;
                half4 main(float2 p) {
                    half4 c = content.eval(p + float2(0, 64));
                    return half4(c.r, c.b, 0, c.a);
                }
                """
                    .trimIndent(),
            )
        setContent {
            val layer = rememberGraphicsLayer()
            Canvas(Modifier.size(64.dp, 32.dp).testTag("replay")) {
                layer.record(this, layoutDirection, IntSize(128, 64)) {
                    drawRect(Color.Red)
                    for (x in 1 until 128 step 2) {
                        drawRect(Color.Blue, Offset(x.toFloat(), 0f), Size(1f, 64f))
                    }
                    drawRect(Color.Blue, Offset(96f, 48f), Size(32f, 16f))
                }
                val atlas =
                    replay.record(
                        layer,
                        this,
                        layoutDirection,
                        listOf(IntSize(128, 64), IntSize(64, 32)),
                        listOf(IntRect(0, 0, 128, 64), IntRect(0, 64, 64, 96)).map {
                            MipTile(it, it)
                        },
                        0,
                        listOf(reduce),
                        IntSize(128, 96),
                    ) {}
                drawRect(ShaderBrush(atlas.bind(present)))
            }
        }
        val pixels = onNodeWithTag("replay").captureToImage().toPixelMap()
        val stripe = pixels[10, 10]
        assertTrue(stripe.red in 0.48f..0.52f && stripe.green in 0.48f..0.52f)
        assertTrue(stripe.blue < .01f && stripe.alpha > .99f)
        assertTrue(pixels[60, 30].green > .99f)
    }

    @Test
    fun retainedReplayAtlasKeepsTheRecordedBasePixels() = runRenderTest {
        val recorder = PictureRecorder()
        val replay = recorder.use {
            val target = it.beginRecording(Rect.makeWH(64f, 32f)).asComposeCanvas()
            assertNotNull(target.mipReplay(deferred = true))
        }
        val reduce =
            RuntimeShader(
                """
                uniform shader content;
                half4 main(float2 p) { return content.eval(p * 2.0); }
                """
                    .trimIndent(),
            )
        val present =
            RuntimeShader(
                """
                uniform shader content;
                half4 main(float2 p) { return content.eval(p); }
                """
                    .trimIndent(),
            )
        var color by mutableStateOf(Color.Red)
        var atlas: RecordedMipAtlas? = null
        setContent {
            val layer = rememberGraphicsLayer()
            Canvas(Modifier.size(64.dp, 32.dp).testTag("retained-replay")) {
                layer.record(this, layoutDirection, IntSize(128, 64)) { drawRect(color) }
                // The atlas is recorded once and then only sampled, which is what a retained
                // pyramid does across source updates.
                val packed =
                    atlas
                        ?: replay
                            .record(
                                layer,
                                this,
                                layoutDirection,
                                listOf(IntSize(128, 64), IntSize(64, 32)),
                                listOf(IntRect(0, 0, 128, 64), IntRect(0, 64, 64, 96)).map {
                                    MipTile(it, it)
                                },
                                0,
                                listOf(reduce),
                                IntSize(128, 96),
                            ) {}
                            .also { atlas = it }
                drawRect(ShaderBrush(packed.bind(present)))
            }
        }
        val first = onNodeWithTag("retained-replay").captureToImage().toPixelMap()
        color = Color.Blue
        waitForIdle()
        val second = onNodeWithTag("retained-replay").captureToImage().toPixelMap()
        val before = first[32, 16]
        val after = second[32, 16]
        assertTrue(
            before.red > .9f && after.red > .9f && after.blue < .1f,
            "A retained replay atlas keeps the base pixels it recorded, so the replay path has to " +
                "re-record after a source update: $before -> $after",
        )
    }
}
