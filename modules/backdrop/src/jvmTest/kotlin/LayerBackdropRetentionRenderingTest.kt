package top.ltfan.m3x.backdrop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import top.ltfan.m3x.backdrop.backdrops.LayerBackdrop
import top.ltfan.m3x.backdrop.backdrops.layerBackdrop
import top.ltfan.m3x.backdrop.backdrops.rememberLayerBackdrop
import top.ltfan.m3x.backdrop.effects.mipOptics

class LayerBackdropRetentionRenderingTest {
    @Test
    fun retainedBackgroundRecolorsStationaryGlass() = verifyStationaryGlass { ColorSwatch(it) }

    @Test
    fun retainedDrawRecolorsStationaryGlass() = verifyStationaryGlass { color ->
        Canvas(Modifier.fillMaxSize()) { drawRect(color.value) }
    }

    @Test
    fun retainedLayerAlphaRecolorsStationaryGlass() = verifyStationaryGlass { color ->
        Box(Modifier.fillMaxSize().background(Color.Red))
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer { alpha = if (color.value == Color.Blue) 1f else 0f }
                .background(Color.Blue),
        )
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer { alpha = if (color.value == Color.Green) 1f else 0f }
                .background(Color.Green),
        )
    }

    private fun verifyStationaryGlass(background: @Composable (State<Color>) -> Unit) =
        runRenderTest {
            val color = mutableStateOf(Color.Red)
            lateinit var layer: LayerBackdrop
            setContent {
                layer = rememberLayerBackdrop()
                Box(Modifier.size(100.dp).testTag("scene")) {
                    Box(Modifier.fillMaxSize().layerBackdrop(layer).graphicsLayer {}) {
                        background(color)
                    }
                    Box(
                        Modifier.offset(20.dp, 20.dp)
                            .size(60.dp)
                            .graphicsLayer {}
                            .drawBackdrop(layer, { RectangleShape }) {
                                mipOptics(
                                    current,
                                    5f,
                                    lens = BackdropLens.None,
                                    blurFill = BackdropBlurFill.None,
                                    edgeBleed = BackdropEdgeBleed.None,
                                    face = BackdropFace.None,
                                    downsample = BackdropDownsample.Fixed(.25f),
                                )
                            },
                    )
                }
            }
            for (next in listOf(Color.Red, Color.Blue, Color.Green, Color.Red)) {
                val before = layer.sourceRevision
                runOnIdle { color.value = next }
                waitForIdle()
                val pixels = onNodeWithTag("scene").captureToImage().toPixelMap()
                assertEquals(next, pixels[5, 5])
                assertEquals(next, pixels[50, 50], "revision $before -> ${layer.sourceRevision}")
            }
        }

    @Test
    fun independentChildInvalidatesOnlyItsCapture() = runRenderTest {
        val color = mutableStateOf(Color.Red)
        val other = mutableStateOf(Color.Blue)
        lateinit var source: LayerBackdrop
        setContent {
            source = rememberLayerBackdrop()
            Box(Modifier.size(80.dp)) {
                Canvas(Modifier.size(40.dp).layerBackdrop(source).graphicsLayer {}) {
                    drawRect(color.value)
                }
                Canvas(Modifier.offset(40.dp).size(40.dp).graphicsLayer {}) {
                    drawRect(other.value)
                }
            }
        }
        waitForIdle()
        var revision = source.sourceRevision
        runOnIdle { other.value = Color.Green }
        waitForIdle()
        assertEquals(revision, source.sourceRevision)
        for (next in listOf(Color.Green, Color.Blue, Color.Red)) {
            runOnIdle { color.value = next }
            waitForIdle()
            assertTrue(source.sourceRevision > revision)
            revision = source.sourceRevision
        }
    }

    @Test
    fun movingASourceRefreshesConsumersWithoutStalePixels() = runRenderTest {
        val x = mutableFloatStateOf(0f)
        var recordings = 0
        val sourceDraw: ContentDrawScope.() -> Unit = {
            recordings++
            drawRect(
                Brush.horizontalGradient(
                    listOf(Color.Red, Color.Blue),
                    startX = 0f,
                    endX = 180f,
                ),
            )
        }
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                val source = rememberLayerBackdrop(tileMode = TileMode.Decal, onDraw = sourceDraw)
                Box(Modifier.size(width = 220.dp, height = 100.dp).testTag("moving-source")) {
                    Box(
                        Modifier.offset { IntOffset(x.floatValue.toInt(), 0) }
                            .size(width = 180.dp, height = 100.dp)
                            .layerBackdrop(source),
                    )
                    SourceConsumer(
                        source,
                        Modifier.offset(80.dp, 20.dp).size(width = 40.dp, height = 60.dp),
                    )
                }
            }
        }
        waitForIdle()
        onNodeWithTag("moving-source").captureToImage()
        waitForIdle()
        val before = onNodeWithTag("moving-source").captureToImage().toPixelMap()[100, 50]
        val initialRecordings = recordings
        assertTrue(initialRecordings > 0)

        runOnIdle { x.floatValue = -40f }
        waitForIdle()
        val after = onNodeWithTag("moving-source").captureToImage().toPixelMap()[100, 50]

        assertTrue(
            after.blue > before.blue + .15f,
            "source coordinates must update without stale pixels: before=$before, after=$after",
        )
    }

    @Test
    fun successfulSourceRecordingInvalidatesConsumersOfTheOldPixels() = runRenderTest {
        val color = mutableStateOf(Color.Red)
        var recordings = 0
        val sourceDraw: ContentDrawScope.() -> Unit = {
            recordings++
            drawRect(color.value)
        }
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                val source = rememberLayerBackdrop(tileMode = TileMode.Decal, onDraw = sourceDraw)
                Box(Modifier.size(100.dp).testTag("recording-source")) {
                    Box(Modifier.size(60.dp).layerBackdrop(source))
                    SourceConsumer(
                        source,
                        Modifier.offset(20.dp, 20.dp).size(40.dp),
                    )
                }
            }
        }
        waitForIdle()
        onNodeWithTag("recording-source").captureToImage()
        waitForIdle()
        assertTrue(
            onNodeWithTag("recording-source").captureToImage().toPixelMap()[40, 40].red > .98f,
        )
        val initialRecordings = recordings

        runOnIdle { color.value = Color.Blue }
        waitForIdle()
        val changed = onNodeWithTag("recording-source").captureToImage().toPixelMap()[40, 40]

        assertTrue(
            recordings > initialRecordings,
            "source revision must trigger a new recording: before=$initialRecordings, after=$recordings",
        )
        assertTrue(
            changed.blue > .98f,
            "consumer must observe the successful source revision: $changed",
        )
    }

    @Test
    fun compositionDrawnColorChangesRerecordTheSource() = runRenderTest {
        val color = mutableStateOf(Color.Red)
        var recordings = 0
        setContent {
            val layer =
                rememberLayerBackdrop(
                    tileMode = TileMode.Decal,
                    onDraw = {
                        recordings++
                        drawContent()
                    },
                )
            val source = remember(layer) { BackdropLayerHandle(layer) }
            BackdropHost(source) {
                Box(Modifier.size(100.dp).testTag("composition-source")) {
                    Box(
                        Modifier.size(60.dp).captureBackdrop(source).background(color.value),
                    )
                    SourceConsumer(
                        layer,
                        Modifier.offset(20.dp, 20.dp).size(40.dp),
                    )
                }
            }
        }
        waitForIdle()
        onNodeWithTag("composition-source").captureToImage()
        waitForIdle()
        val initialRecordings = recordings

        runOnIdle { color.value = Color.Blue }
        waitForIdle()
        val changed = onNodeWithTag("composition-source").captureToImage().toPixelMap()[40, 40]

        assertTrue(
            recordings > initialRecordings,
            "composition changes must initiate a new recording",
        )
        assertTrue(changed.blue > .98f, "consumer must receive the composition color: $changed")
    }

    @Test
    fun descendantCompositionColorChangesRerecordTheSource() = runRenderTest {
        val color = mutableStateOf(Color.Red)
        var recordings = 0
        setContent {
            val layer =
                rememberLayerBackdrop(
                    tileMode = TileMode.Decal,
                    onDraw = {
                        recordings++
                        drawContent()
                    },
                )
            val source = remember(layer) { BackdropLayerHandle(layer) }
            BackdropHost(source) {
                Box(Modifier.size(100.dp).testTag("descendant-source")) {
                    Box(Modifier.size(60.dp).captureBackdrop(source)) {
                        ColorSwatch(color)
                    }
                    SourceConsumer(
                        layer,
                        Modifier.offset(20.dp, 20.dp).size(40.dp),
                    )
                }
            }
        }
        waitForIdle()
        onNodeWithTag("descendant-source").captureToImage()
        waitForIdle()
        val initialRecordings = recordings

        runOnIdle { color.value = Color.Blue }
        waitForIdle()
        val changed = onNodeWithTag("descendant-source").captureToImage().toPixelMap()[40, 40]

        assertTrue(
            recordings > initialRecordings,
            "descendant composition changes must initiate a new recording",
        )
        assertTrue(changed.blue > .98f, "consumer must receive the descendant color: $changed")
    }

    @Composable
    private fun ColorSwatch(color: State<Color>) {
        Box(Modifier.fillMaxSize().background(color.value))
    }

    @Composable
    private fun SourceConsumer(source: LayerBackdrop, modifier: Modifier) {
        Box(
            modifier.drawBackdrop(source, { RectangleShape }) {
                val material = image {
                    source()
                    clipSurface()
                }
                group { draw(material) }
            },
        )
    }
}
