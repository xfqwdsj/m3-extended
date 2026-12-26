package top.ltfan.m3x.backdrop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import top.ltfan.m3x.backdrop.effects.backdropShader
import top.ltfan.m3x.backdrop.effects.fusedShader

class BackdropFusionTest {
    @Test
    fun equalClipBranchesShareARecordingAcrossOutputRoles() = runRenderTest {
        setContent {
            val graphics = LocalGraphicsContext.current
            val renderer = remember(graphics) { BackdropRenderer { graphics } }
            DisposableEffect(renderer) { onDispose { renderer.close() } }
            Canvas(Modifier.size(40.dp).testTag("clips")) {
                val graph = BackdropRenderScope(this, size, RectangleShape, layoutDirection)
                val a = graph.image {
                    source()
                    clipSurface()
                }
                val b = graph.image {
                    source()
                    clipSurface()
                }
                graph.replace(a)
                graph.export(b)
                renderer.resolve(graph, Rect(Offset.Zero, size))
                renderer.beginFrame()
                renderer.prepare(this, b) { drawRect(Color.Red) }
                renderer.draw(this) { drawRect(Color.Red) }
                assertEquals(1L, renderer.recordingCount(a.index))
                assertEquals(0L, renderer.recordingCount(b.index))
            }
        }
        assertEquals(Color.Red, onNodeWithTag("clips").captureToImage().toPixelMap()[8, 8])
    }

    @Test
    fun destinationChainKeepsClearLocalAndRetainsExportedImages() = runRenderTest {
        val export = mutableStateOf(false)
        setContent {
            val graphics = LocalGraphicsContext.current
            val renderer = remember(graphics) { BackdropRenderer { graphics } }
            DisposableEffect(renderer) { onDispose { renderer.close() } }
            Canvas(Modifier.size(40.dp).testTag("layer")) {
                val graph = BackdropRenderScope(this, size, RectangleShape, layoutDirection)
                graph.paint { drawRect(Color.Red) }
                val first = graph.current
                if (export.value) graph.export(first)
                graph.clear(Rect(0f, 0f, 20f, 40f))
                val second = graph.current
                graph.paint {
                    drawRect(
                        Color.Blue,
                        Offset(10f, 0f),
                        Size(20f, 40f),
                        blendMode = BlendMode.SrcIn,
                    )
                }
                renderer.resolve(graph, Rect(Offset.Zero, size))
                renderer.beginFrame()
                drawRect(Color.Green)
                renderer.draw(this) {}
                assertEquals(if (export.value) 1L else 0L, renderer.recordingCount(first.index))
                assertEquals(0L, renderer.recordingCount(second.index))
                assertEquals(1L, renderer.recordingCount(graph.current.index))
            }
        }
        for (retain in listOf(false, true, false)) {
            runOnIdle { export.value = retain }
            val pixels = onNodeWithTag("layer").captureToImage().toPixelMap()
            assertEquals(Color.Green, pixels[15, 20])
            assertEquals(Color.Blue, pixels[25, 20])
            assertEquals(Color.Red, pixels[35, 20])
        }
    }

    @Test
    fun compositeAndMaskShareOnlyTheTransparentDestination() = runRenderTest {
        setContent {
            val graphics = LocalGraphicsContext.current
            val renderer = remember(graphics) { BackdropRenderer { graphics } }
            DisposableEffect(renderer) { onDispose { renderer.close() } }
            Canvas(Modifier.size(40.dp).testTag("mask")) {
                val graph = BackdropRenderScope(this, size, RectangleShape, layoutDirection)
                val stripe = graph.image {
                    paint { drawRect(Color.White, Offset.Zero, Size(20f, 40f)) }
                }
                graph.paint { drawRect(Color.Red) }
                val first = graph.current
                graph.draw(stripe, blendMode = BlendMode.DstOut)
                val second = graph.current
                graph.mask(stripe, inverse = true)
                renderer.resolve(graph, Rect(Offset.Zero, size))
                renderer.beginFrame()
                drawRect(Color.Green)
                renderer.draw(this) {}
                assertEquals(1L, renderer.recordingCount(stripe.index))
                assertEquals(0L, renderer.recordingCount(first.index))
                assertEquals(0L, renderer.recordingCount(second.index))
            }
        }
        val pixels = onNodeWithTag("mask").captureToImage().toPixelMap()
        assertEquals(Color.Green, pixels[10, 20])
        assertEquals(Color.Red, pixels[30, 20])
    }

    @Test
    fun shaderBranchesShareValuesAndRefreshUniforms() = runRenderTest {
        if (!isRuntimeShaderSupported()) return@runRenderTest
        val program =
            backdropShader("uniform float weight;") {
                val blue = stage(input, body = "return c0.bgra;")
                val shifted = sample(blue, "p + float2(12.0, 0.0)")
                val mix = stage(input, shifted, body = "return mix(c0, c1, weight);")
                blend(blend(mix, input, BlendMode.DstIn), blue, BlendMode.DstOver)
            }
        val weight = mutableFloatStateOf(0f)
        setContent {
            val graphics = LocalGraphicsContext.current
            val renderer = remember(graphics) { BackdropRenderer { graphics } }
            DisposableEffect(renderer) { onDispose { renderer.close() } }
            Canvas(Modifier.size(40.dp).testTag("shader")) {
                val graph = BackdropRenderScope(this, size, RectangleShape, layoutDirection)
                graph.effects {
                    fusedShader("branches", program, BackdropSampling.outsets(0f, 0f, 12f, 0f)) {
                        setFloatUniform("weight", weight.floatValue)
                    }
                }
                renderer.resolve(graph, Rect(Offset.Zero, size))
                renderer.beginFrame()
                renderer.draw(this) { bounds ->
                    drawRect(Color.Red, bounds.topLeft, bounds.size)
                    drawRect(Color.Green, Offset(30f, 0f), Size(22f, 40f))
                }
            }
        }
        for (v in listOf(0f, 1f, 0f)) {
            runOnIdle { weight.floatValue = v }
            val pixels = onNodeWithTag("shader").captureToImage().toPixelMap()
            assertEquals(if (v == 0f) Color.Red else Color.Blue, pixels[10, 20])
            assertEquals(if (v == 0f) Color.Red else Color.Green, pixels[20, 20])
        }
    }

    @Test
    fun translucentBlendsPreservePremultipliedChannelsAndAlpha() = runRenderTest {
        if (!isRuntimeShaderSupported()) return@runRenderTest
        // Red destination and green source each have half coverage. Blue reports result alpha.
        val cases =
            listOf(
                BlendMode.Clear to Color.Black,
                BlendMode.Src to Color(0f, .5f, .5f),
                BlendMode.Dst to Color(.5f, 0f, .5f),
                BlendMode.SrcOver to Color(.25f, .5f, .75f),
                BlendMode.DstOver to Color(.5f, .25f, .75f),
                BlendMode.SrcIn to Color(0f, .25f, .25f),
                BlendMode.DstIn to Color(.25f, 0f, .25f),
                BlendMode.SrcOut to Color(0f, .25f, .25f),
                BlendMode.DstOut to Color(.25f, 0f, .25f),
                BlendMode.SrcAtop to Color(.25f, .25f, .5f),
                BlendMode.DstAtop to Color(.25f, .25f, .5f),
                BlendMode.Xor to Color(.25f, .25f, .5f),
                BlendMode.Plus to Color(.5f, .5f, 1f),
                BlendMode.Modulate to Color(0f, 0f, .25f),
                BlendMode.Multiply to Color(.25f, .25f, .75f),
                BlendMode.Screen to Color(.5f, .5f, .75f),
            )
        val program = backdropShader {
            val dst = stage(input, body = "return c0 * 0.5;")
            val src = stage(dst, body = "return c0.grba;")
            val results = cases.map { blend(dst, src, it.first) }
            val selection = buildString {
                for (i in 0 until results.lastIndex) append(
                    "if (p.x < ${i + 1}.0) return float4(c$i.rga, 1.0);",
                )
                append("return float4(c${results.lastIndex}.rga, 1.0);")
            }
            stage(*results.toTypedArray(), body = selection)
        }
        setContent {
            val graphics = LocalGraphicsContext.current
            val renderer = remember(graphics) { BackdropRenderer { graphics } }
            DisposableEffect(renderer) { onDispose { renderer.close() } }
            Canvas(Modifier.size(40.dp).testTag("blends")) {
                val graph = BackdropRenderScope(this, size, RectangleShape, layoutDirection)
                graph.effects { fusedShader("modes", program, BackdropSampling.Identity) }
                renderer.resolve(graph, Rect(Offset.Zero, size))
                renderer.beginFrame()
                renderer.draw(this) { drawRect(Color.Red) }
            }
        }
        val pixels = onNodeWithTag("blends").captureToImage().toPixelMap()
        cases.forEachIndexed { i, [mode, expected] ->
            val result = pixels[i, 20]
            assertTrue(
                abs(result.red - expected.red) <= .01f &&
                    abs(result.green - expected.green) <= .01f &&
                    abs(result.blue - expected.blue) <= .01f,
                "$mode: $result, expected $expected",
            )
        }
    }
}
