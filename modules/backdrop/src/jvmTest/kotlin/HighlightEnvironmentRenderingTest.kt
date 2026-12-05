package top.ltfan.m3x.backdrop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import top.ltfan.m3x.backdrop.backdrops.layerBackdrop
import top.ltfan.m3x.backdrop.backdrops.rememberLayerBackdrop
import top.ltfan.m3x.backdrop.highlight.Highlight
import top.ltfan.m3x.backdrop.highlight.HighlightEnvironment
import top.ltfan.m3x.backdrop.highlight.HighlightReflectionSampling
import top.ltfan.m3x.backdrop.highlight.highlight

class HighlightEnvironmentRenderingTest {
    @Test
    fun reflectionModeCanChangeWithoutRedeclaringTheGraph() = runRenderTest {
        val mode = mutableStateOf(HighlightEnvironment.None)
        val samplingMode = mutableStateOf(HighlightReflectionSampling.Projected)
        var declarations = 0
        setContent {
            val backdrop = rememberLayerBackdrop()
            Box(Modifier.size(60.dp).testTag("reflection-mode")) {
                Canvas(Modifier.fillMaxSize().layerBackdrop(backdrop)) { drawRect(Color.Red) }
                Box(
                    Modifier.offset(10.dp, 10.dp).size(40.dp).drawBackdrop(
                        backdrop,
                        { RectangleShape },
                    ) {
                        declarations++
                        val sourceImage = image { source() }
                        replace(image { paint { drawRect(Color.Black) } })
                        highlight(environment = sourceImage) {
                            lights = emptyList()
                            height = 2.8.dp
                            roughness = 0f
                            environment = mode.value
                            sampling = samplingMode.value
                        }
                    },
                )
            }
        }
        fun edge() = onNodeWithTag("reflection-mode").captureToImage().toPixelMap()[30, 10]
        assertEquals(Color.Black, edge())
        val initialDeclarations = runOnIdle { declarations }
        runOnIdle { mode.value = HighlightEnvironment.Plane }
        val projected = edge()
        assertTrue(projected.red > projected.blue + .01f, "projected=$projected")
        runOnIdle { samplingMode.value = HighlightReflectionSampling.Integrated }
        val integrated = edge()
        assertTrue(integrated.red > integrated.blue + .01f, "integrated=$integrated")
        runOnIdle { mode.value = HighlightEnvironment.None }
        assertEquals(Color.Black, edge())
        assertEquals(initialDeclarations, runOnIdle { declarations })
    }

    @Test
    fun contourColorSpreadExtendsDarkReflectionWithoutAveragingTheCore() = runRenderTest {
        val radius = mutableStateOf(0.dp)
        val objectVisible = mutableStateOf(true)
        val environmentColor = Color(0xffdadfe5)
        val materialColor = Color(0xffaab1bc)
        setContent {
            Box(Modifier.size(120.dp, 96.dp).testTag("contour-spread")) {
                val backdrop = rememberLayerBackdrop()
                Canvas(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                    drawRect(environmentColor)
                    if (objectVisible.value) {
                        drawRect(Color(0xff13171e), Offset(56f, 0f), Size(8f, 20f))
                    }
                }
                Box(
                    Modifier.offset(20.dp, 20.dp).size(80.dp, 56.dp).drawBackdrop(
                        backdrop,
                        { RectangleShape },
                    ) {
                        val environment = image { source() }
                        replace(
                            image {
                                paint { drawRect(materialColor) }
                                clipSurface()
                            },
                        )
                        highlight(
                            Highlight(
                                width = 1.dp,
                                height = 2.8.dp,
                                environment = HighlightEnvironment.Plane,
                                roughness = 0f,
                                contourColorSpread = radius.value,
                            ),
                            environment,
                        )
                    },
                )
            }
        }

        fun capture() = onNodeWithTag("contour-spread").captureToImage().toPixelMap()
        val sharp = capture()
        runOnIdle { radius.value = 6.dp }
        val spread = capture()
        fun step(image: PixelMap): Float =
            (51..69).maxOf { x -> abs(image[x, 20].luminance() - image[x + 1, 20].luminance()) }

        assertTrue(spread[65, 20].luminance() < sharp[65, 20].luminance() - .006f)
        assertTrue(abs(spread[60, 20].luminance() - sharp[60, 20].luminance()) <= .006f)
        assertTrue(step(spread) < step(sharp), "sharp=${step(sharp)}, spread=${step(spread)}")
        assertEquals(sharp[70, 30], spread[70, 30])

        runOnIdle { objectVisible.value = false }
        val flatSpread = capture()
        runOnIdle { radius.value = 0.dp }
        val flatSharp = capture()
        assertEquals(flatSharp[60, 20], flatSpread[60, 20])
    }

    @Test
    fun bandUsesLiveExteriorColorsAtShallowSlopesAndPreservesDestination() = runRenderTest {
        val exterior = mutableStateOf(Color.Red)
        val interior = mutableStateOf(Color.Green)
        val model = mutableStateOf(HighlightEnvironment.Plane)
        val roughness = mutableStateOf(.4f)
        val material = Color(0xff202020)
        setContent {
            val backdrop = rememberLayerBackdrop()
            Box(Modifier.size(120.dp, 100.dp).testTag("environment-model")) {
                Canvas(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                    drawRect(exterior.value)
                    drawRect(interior.value, Offset(20f, 20f), Size(80f, 60f))
                }
                Box(
                    Modifier.offset(20.dp, 20.dp).size(80.dp, 60.dp).drawBackdrop(
                        backdrop,
                        { RoundedCornerShape(12.dp) },
                    ) {
                        val environment = image { source() }
                        replace(
                            image {
                                paint { drawRect(material) }
                                clipSurface()
                            },
                        )
                        highlight(
                            Highlight(
                                width = 8.dp,
                                height = .7.dp,
                                lights = emptyList(),
                                environment = model.value,
                                roughness = roughness.value,
                            ),
                            environment,
                        )
                    },
                )
            }
        }
        val plane = onNodeWithTag("environment-model").captureToImage().toPixelMap()
        runOnIdle { model.value = HighlightEnvironment.ParallelLightBand }
        val red = onNodeWithTag("environment-model").captureToImage().toPixelMap()
        assertEquals(material, red[60, 50])
        assertEquals(plane[60, 25], material)
        assertTrue(red[60, 25].red > red[60, 25].blue + .005f, "red=${red[60, 25]}")
        runOnIdle { interior.value = Color.Magenta }
        val changedInterior = onNodeWithTag("environment-model").captureToImage().toPixelMap()
        assertEquals(red[60, 25], changedInterior[60, 25])
        runOnIdle { exterior.value = Color.Blue }
        val blue = onNodeWithTag("environment-model").captureToImage().toPixelMap()
        assertTrue(blue[60, 25].blue > blue[60, 25].red + .005f, "blue=${blue[60, 25]}")
        assertEquals(material, blue[60, 50])
        runOnIdle { exterior.value = Color.Red }
        val repeated = onNodeWithTag("environment-model").captureToImage().toPixelMap()
        assertEquals(red[60, 25], repeated[60, 25])
        runOnIdle { roughness.value = 0f }
        val sharp = onNodeWithTag("environment-model").captureToImage().toPixelMap()
        assertTrue(sharp[60, 25].red > sharp[60, 25].blue + .005f)
        assertEquals(material, sharp[60, 50])
    }
}
