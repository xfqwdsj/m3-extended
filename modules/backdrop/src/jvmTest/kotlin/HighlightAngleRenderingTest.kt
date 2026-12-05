package top.ltfan.m3x.backdrop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue
import top.ltfan.m3x.backdrop.backdrops.layerBackdrop
import top.ltfan.m3x.backdrop.backdrops.rememberLayerBackdrop
import top.ltfan.m3x.backdrop.highlight.Highlight
import top.ltfan.m3x.backdrop.highlight.HighlightLight
import top.ltfan.m3x.backdrop.highlight.highlight
import top.ltfan.math.Angle
import top.ltfan.math.AngleArc
import top.ltfan.math.degrees

class HighlightAngleRenderingTest {
    @Test
    fun sourceAngleSelectsTheFacingBoundary() {
        val fromTop = captureRectangle(lightHighlight(ScreenAngle.Top))
        val fromBottom = captureRectangle(lightHighlight(ScreenAngle.Bottom))
        val fromLeft = captureRectangle(lightHighlight(ScreenAngle.Left))
        val fromRight = captureRectangle(lightHighlight(ScreenAngle.Right))
        assertTrue(fromTop[80, 41].alpha > fromTop[80, 118].alpha + .1f)
        assertTrue(fromBottom[80, 118].alpha > fromBottom[80, 41].alpha + .1f)
        assertTrue(fromLeft[41, 80].alpha > fromLeft[118, 80].alpha + .1f)
        assertTrue(fromRight[118, 80].alpha > fromRight[41, 80].alpha + .1f)
    }

    @Test
    fun absoluteWidthProfileChangesThePhysicalBevelLength() {
        val narrow =
            captureRectangle(
                lightHighlight()
                    .copy(
                        width = 6.dp,
                        height = 24.dp,
                        widthProfile = angleProfile { response(45.degrees, 135.degrees, 1f) },
                    ),
            )
        val wide =
            captureRectangle(
                lightHighlight()
                    .copy(
                        width = 6.dp,
                        height = 24.dp,
                        widthProfile = angleProfile { response(45.degrees, 135.degrees, 4f) },
                    ),
            )

        assertTrue(wide[80, 49].alpha > .2f)
        assertTrue(narrow[80, 49].alpha < .02f)
        assertTrue(wide[80, 110].alpha < .02f)
    }

    @Test
    fun bottomNormalRangeExcludesLight() {
        val normal = captureRectangle(uniformHighlight(width = 8.dp))
        val seam =
            captureRectangle(
                uniformHighlight(width = 8.dp)
                    .copy(
                        disabledNormalAngles =
                            setOf(AngleArc.positiveBetween(ScreenAngle.Bottom, ScreenAngle.Bottom)),
                    ),
            )
        assertTrue(normal[80, 118].alpha > .02f)
        assertTrue(seam[80, 118].alpha < .001f)
        assertTrue(seam[80, 41].alpha > .02f)
    }

    private fun lightHighlight(sourceAngle: Angle = ScreenAngle.Top): Highlight.Contour =
        Highlight(
            width = 8.dp,
            height = 8.dp,
            lights = listOf(HighlightLight(sourceAngle, Color.White)),
            environmentGain = 0f,
            maximumLuminanceGain = .5f,
        )

    private fun captureRectangle(config: Highlight): PixelMap = captureShape(config, RectangleShape)

    private fun captureShape(config: Highlight, shape: Shape): PixelMap {
        lateinit var pixels: PixelMap
        runRenderTest {
            setContent {
                val backdrop = rememberLayerBackdrop()
                Box(Modifier.size(160.dp).testTag("root")) {
                    Box(Modifier.fillMaxSize().layerBackdrop(backdrop))
                    Box(
                        Modifier.offset(40.dp, 40.dp)
                            .size(80.dp)
                            .drawBackdrop(
                                backdrop = backdrop,
                                shape = { shape },
                                render = {
                                    val material = image {
                                        source()
                                        clipSurface()
                                    }
                                    draw(material)
                                    highlight(config)
                                },
                            ),
                    )
                }
            }
            waitForIdle()
            pixels = onNodeWithTag("root").captureToImage().toPixelMap()
        }
        return pixels
    }
}
