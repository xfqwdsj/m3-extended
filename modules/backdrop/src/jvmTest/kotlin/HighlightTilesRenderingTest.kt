package top.ltfan.m3x.backdrop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue
import top.ltfan.m3x.backdrop.backdrops.layerBackdrop
import top.ltfan.m3x.backdrop.backdrops.rememberCanvasBackdrop
import top.ltfan.m3x.backdrop.backdrops.rememberLayerBackdrop
import top.ltfan.m3x.backdrop.highlight.Highlight
import top.ltfan.m3x.backdrop.highlight.HighlightSdfBackend
import top.ltfan.m3x.backdrop.highlight.HighlightSdfMode
import top.ltfan.m3x.backdrop.highlight.HighlightSdfSettings
import top.ltfan.m3x.backdrop.highlight.LocalHighlightSdfSettings
import top.ltfan.m3x.backdrop.highlight.highlight
import top.ltfan.m3x.capsule.ContinuousCapsule
import top.ltfan.m3x.capsule.ContinuousRoundedRectangle

class HighlightTilesRenderingTest {
    @Test
    fun subpixelContinuousCornersDoNotExposeTileEdges() = runRenderTest {
        val shape = mutableStateOf<Shape>(ContinuousCapsule)
        val shift = mutableFloatStateOf(0f)
        val highlighted = mutableStateOf(false)
        val environment = mutableStateOf(false)
        val sdf =
            mutableStateOf(HighlightSdfSettings(HighlightSdfMode.Off, HighlightSdfBackend.Cpu))
        setContent {
            CompositionLocalProvider(LocalHighlightSdfSettings provides sdf.value) {
                val source = rememberCanvasBackdrop { drawRect(Color(.18f, .23f, .3f)) }
                Box(Modifier.size(200.dp, 140.dp).background(Color.White).testTag("tile-seams")) {
                    Box(
                        Modifier.offset(30.dp, 30.dp)
                            .size(140.dp, 80.dp)
                            .graphicsLayer {
                                translationX = shift.floatValue
                                translationY = shift.floatValue
                            }
                            .drawBackdrop(source, { shape.value }) {
                                val input = image { source() }
                                val material = image {
                                    replace(input)
                                    clipSurface()
                                }
                                draw(material)
                                if (highlighted.value) {
                                    if (environment.value) highlight(Highlight.Default, input)
                                    else
                                        highlight(
                                            Highlight.Default.copy(
                                                environmentGain = 0f,
                                                reflectionTint = 0f,
                                            ),
                                        )
                                }
                            },
                    )
                }
            }
        }
        for (surface in listOf(ContinuousCapsule, ContinuousRoundedRectangle(24.dp))) {
            for (fraction in listOf(0f, .5f)) {
                for (withEnvironment in listOf(false, true)) {
                    runOnIdle {
                        shape.value = surface
                        shift.floatValue = fraction
                        environment.value = withEnvironment
                        highlighted.value = false
                    }
                    val baseline = onNodeWithTag("tile-seams").captureToImage().toPixelMap()
                    runOnIdle { highlighted.value = true }
                    val actual = onNodeWithTag("tile-seams").captureToImage().toPixelMap()
                    for (y in 50..90) for (x in 60..140) {
                        val a = actual[x, y]
                        val b = baseline[x, y]
                        val error =
                            maxOf(abs(a.red - b.red), abs(a.green - b.green), abs(a.blue - b.blue))
                        assertTrue(
                            error < .02f,
                            "shape=$surface shift=$fraction environment=$withEnvironment pixel=($x,$y) actual=$a baseline=$b",
                        )
                    }
                }
            }
        }
        for (backend in listOf(HighlightSdfBackend.Cpu, HighlightSdfBackend.Gpu)) {
            runOnIdle {
                shape.value = ContinuousCapsule
                shift.floatValue = .5f
                environment.value = false
                highlighted.value = false
                sdf.value = HighlightSdfSettings(HighlightSdfMode.On, backend)
            }
            val baseline = onNodeWithTag("tile-seams").captureToImage().toPixelMap()
            runOnIdle { highlighted.value = true }
            repeat(8) {
                mainClock.advanceTimeByFrame()
                waitForIdle()
            }
            val actual = onNodeWithTag("tile-seams").captureToImage().toPixelMap()
            for ((x, y) in listOf(100 to 51, 100 to 89, 51 to 70, 149 to 70)) {
                val a = actual[x, y]
                val b = baseline[x, y]
                val error = maxOf(abs(a.red - b.red), abs(a.green - b.green), abs(a.blue - b.blue))
                assertTrue(error < .02f, "$backend pixel=($x,$y) actual=$a baseline=$b")
            }
        }
    }

    @Test
    fun genericTilesMatchTheAnalyticSurfaceAcrossWidthAndColorSourceUpdates() = runRenderTest {
        val generic = mutableStateOf(false)
        val width = mutableFloatStateOf(5f)
        val gain = mutableFloatStateOf(.5f)
        val genericRectangle =
            object : Shape {
                override fun createOutline(
                    size: Size,
                    layoutDirection: LayoutDirection,
                    density: Density,
                ): Outline = Outline.Generic(Path().apply { addRect(Rect(Offset.Zero, size)) })
            }
        setContent {
            val backdrop = rememberLayerBackdrop()
            Box(Modifier.size(120.dp).testTag("highlight-tiles")) {
                Canvas(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                    drawRect(
                        Brush.linearGradient(
                            listOf(Color.Red, Color.Blue, Color.Green),
                            Offset.Zero,
                            Offset(120f, 120f),
                        ),
                    )
                }
                Box(
                    Modifier.offset(20.dp, 20.dp)
                        .size(80.dp)
                        .drawBackdrop(
                            backdrop = backdrop,
                            shape = { if (generic.value) genericRectangle else RectangleShape },
                            render = {
                                val environment = image { source() }
                                val material = image {
                                    replace(environment)
                                    clipSurface()
                                }
                                draw(material)
                                highlight(
                                    uniformHighlight(
                                        width = width.floatValue.dp,
                                        height = 6.dp,
                                        intensity = .1f,
                                        environmentGain = gain.floatValue,
                                    ),
                                    environment = environment,
                                )
                            },
                        ),
                )
            }
        }
        for (response in listOf(0f, 1f)) for (band in listOf(.25f, 5f, 40f, 3f)) {
            runOnIdle {
                gain.floatValue = response
                width.floatValue = band
                generic.value = false
            }
            val expected = onNodeWithTag("highlight-tiles").captureToImage().toPixelMap()
            runOnIdle { generic.value = true }
            val actual = onNodeWithTag("highlight-tiles").captureToImage().toPixelMap()
            for (y in 20 until 100) for (x in 20 until 100) {
                // The two adjacent faces have different valid normals on a medial-axis tie.
                if (minOf(x - 20, 99 - x) == minOf(y - 20, 99 - y)) continue
                val a = actual[x, y]
                val e = expected[x, y]
                val error =
                    maxOf(
                        abs(a.red - e.red),
                        abs(a.green - e.green),
                        abs(a.blue - e.blue),
                        abs(a.alpha - e.alpha),
                    )
                assertTrue(
                    error <= .02f,
                    "width=$band, gain=$response, pixel=($x,$y), expected=$e, actual=$a",
                )
            }
        }
    }
}
