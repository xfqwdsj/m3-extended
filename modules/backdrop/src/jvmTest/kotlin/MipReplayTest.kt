package top.ltfan.m3x.backdrop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as ComposeRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.jetbrains.skia.PictureRecorder
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import org.jetbrains.skia.impl.use
import top.ltfan.m3x.backdrop.effects.MipLevelSpan
import top.ltfan.m3x.backdrop.effects.MipMatte
import top.ltfan.m3x.backdrop.effects.MipTile
import top.ltfan.m3x.backdrop.effects.SamplingGrid
import top.ltfan.m3x.backdrop.effects.SamplingLayer
import top.ltfan.m3x.backdrop.internal.BoundaryGeometry
import top.ltfan.m3x.backdrop.internal.RecordedMipAtlas
import top.ltfan.m3x.backdrop.internal.mipReplay

class MipReplayTest {
    @Test
    fun retainedWindowRequiresEveryStackRevision() = runRenderTest {
        val replay =
            PictureRecorder().use {
                assertNotNull(
                    it.beginRecording(Rect.makeWH(64f, 32f)).asComposeCanvas().mipReplay(true),
                )
            }
        lateinit var grid: SamplingGrid
        setContent {
            val page = rememberGraphicsLayer()
            val overlay = rememberGraphicsLayer()
            grid =
                SamplingGrid(
                    page,
                    LocalGraphicsContext.current,
                    1,
                    ComposeRect(0f, 0f, 64f, 32f),
                    IntRect(0, 0, 64, 32),
                    null,
                    true,
                    MipLevelSpan(0, 2, null, IntSize(64, 32)),
                    1f,
                    1f,
                    LayoutDirection.Ltr,
                    replay,
                    1L,
                    .25f,
                    listOf(SamplingLayer(overlay, 2L)),
                )
        }
        runOnIdle {
            val layer = checkNotNull(grid.stack).single()
            assertTrue(grid.covers(grid.copy()))
            assertFalse(grid.covers(grid.copy(revision = 2L)))
            assertFalse(grid.covers(grid.copy(stack = listOf(layer.copy(revision = 3L)))))
            assertFalse(grid.covers(grid.copy(stack = emptyList())))
        }
    }

    @Test
    fun reducedShadowKeepsOffsetAndFullResolutionCoverageAtOddExtents() = runRenderTest {
        val replay =
            PictureRecorder().use {
                val target = it.beginRecording(Rect.makeWH(513f, 515f)).asComposeCanvas()
                assertNotNull(target.mipReplay(deferred = true))
            }
        val outline = Outline.Rectangle(ComposeRect(0f, 0f, 377f, 389f))
        val matte =
            MipMatte(BoundaryGeometry(outline), IntRect(-61, -57, 452, 458), 16f, Offset(7f, 9f))
        var reduced by mutableStateOf(false)
        setContent {
            Canvas(Modifier.size(513.dp, 515.dp).testTag("shadow")) {
                matte.draw(
                    this,
                    IntRect(0, 0, 513, 515),
                    outline,
                    if (reduced) replay else null,
                )
            }
        }
        val before = onNodeWithTag("shadow").captureToImage().toPixelMap()
        reduced = true
        waitForIdle()
        val after = onNodeWithTag("shadow").captureToImage().toPixelMap()
        for (x in 0 until 513) {
            val a = before[x, 250]
            val b = after[x, 250]
            assertTrue(abs(a.alpha - b.alpha) < .04f, "shadow at $x: $a -> $b")
            if (x in 61..437) assertTrue(b.alpha == 1f && b.red == 0f)
        }
        assertTrue(after[438, 250].alpha > after[60, 250].alpha)
    }

    @Test
    fun mattePreservesAtlasTexelsAndRestoresTheCanvasClip() = runRenderTest {
        val outline = Outline.Rectangle(ComposeRect(0f, 0f, 64f, 64f))
        val tile = IntRect(0, 0, 80, 80)
        val slot = IntRect(12, 13, 57, 61)
        val matte = MipMatte(BoundaryGeometry(outline), IntRect(-8, -8, 72, 72), 4f, Offset.Zero)
        setContent {
            val layer = rememberGraphicsLayer()
            Canvas(Modifier.size(80.dp).testTag("atlas")) {
                layer.record(IntSize(40, 40)) { drawRect(Color.Black) }
                drawRect(Color.Red)
                matte.drawFieldShadow(this, layer, tile, slot)
                drawRect(Color.Blue, Offset(20f, 20f), Size(1f, 1f))
            }
        }
        val pixels = onNodeWithTag("atlas").captureToImage().toPixelMap()
        for (y in 8 until 72) {
            for (x in 8 until 72) {
                val expected =
                    when (x) {
                        20 if y == 20 -> Color.Blue
                        in 12 until 57 if y in 13 until 61 -> Color.Red
                        else -> Color.Black
                    }
                assertEquals(expected, pixels[x, y], "Incorrect matte at ($x, $y)")
            }
        }
    }

    @Test
    fun fieldShadowClipsOddDimensionsBesideTheAtlas() = runRenderTest {
        val outline = Outline.Rectangle(ComposeRect(0f, 0f, 63f, 65f))
        val matte = MipMatte(BoundaryGeometry(outline), IntRect(-8, -8, 71, 73), 4f, Offset.Zero)
        val tile = IntRect(7, 2, 86, 83)
        setContent {
            val layer = rememberGraphicsLayer()
            Canvas(Modifier.size(88.dp).testTag("beside")) {
                layer.record(IntSize(40, 41)) { drawRect(Color.Black) }
                drawRect(Color.Red)
                matte.drawFieldShadow(this, layer, tile, null)
            }
        }
        val pixels = onNodeWithTag("beside").captureToImage().toPixelMap()
        for (y in 0 until 88) for (x in 0 until 88) {
            val expected = if (x in 7 until 86 && y in 2 until 83) Color.Black else Color.Red
            assertEquals(expected, pixels[x, y], "Incorrect shadow at ($x, $y)")
        }
    }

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
                    )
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
    fun changingCoverageKeepsTheRecordedSource() = runRenderTest {
        val replay =
            PictureRecorder().use {
                assertNotNull(
                    it.beginRecording(Rect.makeWH(64f, 32f)).asComposeCanvas().mipReplay(true),
                )
            }
        val present =
            RuntimeShader(
                """
                uniform shader content;
                uniform shader coverageMask;
                half4 main(float2 p) {
                  return content.eval(p) * coverageMask.eval(p).a;
                }
                """
                    .trimIndent(),
            )
        val size = IntSize(64, 32)
        val bounds = IntRect(0, 0, 64, 32)
        var atlas: RecordedMipAtlas? = null
        var left by mutableStateOf(0f)
        setContent {
            val layer = rememberGraphicsLayer()
            Canvas(Modifier.size(64.dp, 32.dp).testTag("mask")) {
                val packed =
                    atlas
                        ?: run {
                            layer.record(this, layoutDirection, size) { drawRect(Color.Red) }
                            replay
                                .record(
                                    layer,
                                    this,
                                    layoutDirection,
                                    listOf(size),
                                    listOf(MipTile(bounds, bounds)),
                                    0,
                                    emptyList(),
                                    size,
                                )
                                .also { atlas = it }
                        }
                val x = left
                replay
                    .recordMatte(this, layoutDirection, size) {
                        drawRect(Color.Black, Offset(x, 0f), Size(32f, 32f))
                    }
                    .bind(present)
                drawRect(Color.Blue)
                drawRect(ShaderBrush(packed.bind(present)))
            }
        }
        val before = onNodeWithTag("mask").captureToImage().toPixelMap()
        left = 32f
        waitForIdle()
        val after = onNodeWithTag("mask").captureToImage().toPixelMap()
        assertTrue(before[16, 16].red > .99f && before[48, 16].blue > .99f)
        assertTrue(after[16, 16].blue > .99f && after[48, 16].red > .99f)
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
                            )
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
