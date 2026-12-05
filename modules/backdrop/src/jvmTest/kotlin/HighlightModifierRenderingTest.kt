package top.ltfan.m3x.backdrop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import top.ltfan.m3x.backdrop.backdrops.layerBackdrop
import top.ltfan.m3x.backdrop.backdrops.rememberLayerBackdrop
import top.ltfan.m3x.backdrop.highlight.Highlight
import top.ltfan.m3x.backdrop.highlight.highlight

class HighlightModifierRenderingTest {
    @Test
    fun defaultContourUsesOnlyFixedLightsAndSkipsTheEnvironmentImage() = runRenderTest {
        val supplyEnvironment = mutableStateOf(false)
        val environmentDraws = mutableIntStateOf(0)
        val config = Highlight.Default.copy(width = 3.dp)
        setContent {
            val backdrop = rememberLayerBackdrop()
            Box(Modifier.size(80.dp).testTag("highlight")) {
                Canvas(Modifier.fillMaxSize().layerBackdrop(backdrop)) { drawRect(Color.Black) }
                Box(
                    Modifier.fillMaxSize().drawBackdrop(backdrop, { RectangleShape }) {
                        val environment = image {
                            paint {
                                environmentDraws.intValue++
                                drawRect(Color.Red)
                            }
                        }
                        if (supplyEnvironment.value) highlight(config, environment)
                        else highlight(config)
                    },
                )
            }
        }
        val fixedLight = capture("highlight")
        assertTrue(fixedLight[40, 0].red > .01f)
        runOnIdle { supplyEnvironment.value = true }
        val actual = capture("highlight")
        for (y in 0 until fixedLight.height) {
            for (x in 0 until fixedLight.width) {
                assertEquals(fixedLight[x, y], actual[x, y], "Pixel ($x, $y)")
            }
        }
        assertEquals(0, environmentDraws.intValue)
    }

    @Test
    fun basicModeDetachesEnvironmentSamplingAndUsesStrokeFallbackShape() = runRenderTest {
        val draws = mutableIntStateOf(0)
        val basic = Highlight.Basic(width = 2.dp, colorGain = .5f, color = Color.White)
        val contour = uniformHighlight(width = 6.dp)
        val selected = mutableStateOf<Highlight>(basic)
        setContent {
            Box(Modifier.size(120.dp).testTag("basic-mode")) {
                val source = rememberLayerBackdrop()
                Canvas(Modifier.fillMaxSize().layerBackdrop(source)) {
                    draws.intValue++
                }
                Box(
                    Modifier.offset(20.dp, 20.dp).size(80.dp).drawBackdrop(
                        source,
                        { RectangleShape },
                    ) {
                        val environment = image { source() }
                        when (val config = selected.value) {
                            is Highlight.Contour -> highlight(config, environment)
                            else -> highlight(config)
                        }
                    },
                )
            }
        }
        waitForIdle()
        val basicDraws = draws.intValue
        runOnIdle { selected.value = contour }
        waitForIdle()
        assertEquals(basicDraws, draws.intValue)
        runOnIdle { selected.value = Highlight.None }
        waitForIdle()
        assertTrue(capture("basic-mode")[60, 60].alpha < .001f)
    }

    private fun ComposeUiTest.capture(tag: String): PixelMap =
        onNodeWithTag(tag).captureToImage().toPixelMap()
}
