package top.ltfan.m3x.backdrop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import top.ltfan.m3x.backdrop.backdrops.rememberCanvasBackdrop
import top.ltfan.m3x.backdrop.highlight.Highlight
import top.ltfan.m3x.backdrop.highlight.highlight
import top.ltfan.math.AngleArc

class FixedBandHighlightRenderingTest {
    @Test
    fun fixedBandUsesTheGaussianSourceOnlyWhenEnabled() = runRenderTest {
        val fixedBand = Highlight.FixedBand(width = 6.dp, colorGain = .1f)
        val config = mutableStateOf<Highlight>(fixedBand)
        var sourceDraws = 0
        setContent {
            val backdrop = rememberCanvasBackdrop {
                sourceDraws++
                drawRect(Color.Red, samplingBounds.topLeft, samplingBounds.size)
            }
            Box(
                Modifier.size(64.dp).testTag("fixedBand").drawBackdrop(
                    backdrop,
                    { RectangleShape },
                ) {
                    val sourceImage = current
                    replace(image { fill(Color.Black) })
                    highlight(config.value, sourceImage)
                },
            )
        }
        fun pixels() = onNodeWithTag("fixedBand").captureToImage().toPixelMap()

        val fixed = pixels()[32, 1]
        assertTrue(fixed.red > .025f)
        assertEquals(fixed.red, fixed.blue)
        assertEquals(0, runOnIdle { sourceDraws })

        runOnIdle { config.value = fixedBand.copy(environmentEnabled = true) }
        val filtered = pixels()
        assertTrue(filtered[32, 1].red > fixed.red + .1f)
        assertEquals(Color.Black, filtered[32, 32])
        val enabledDraws = runOnIdle { sourceDraws }
        assertTrue(enabledDraws > 0)

        runOnIdle { config.value = Highlight.Default }
        assertTrue(pixels()[32, 0].red > 0f)
        runOnIdle { config.value = fixedBand }
        assertEquals(fixed, pixels()[32, 1])
        assertEquals(enabledDraws, runOnIdle { sourceDraws })
    }

    @Test
    fun fixedBandUsesAbsoluteWidthAndStrengthProfilesAndExclusions() = runRenderTest {
        val config =
            Highlight.FixedBand(
                width = 6.dp,
                colorGain = .5f,
                widthProfile =
                    angleProfile {
                        response(AngleArc.Full, .5f)
                        response(ScreenAngle.Top, ScreenAngle.Right, 1f)
                    },
                strengthProfile =
                    angleProfile {
                        response(AngleArc.Full, .15f)
                        response(ScreenAngle.Top, ScreenAngle.Right, 1f)
                    },
                disabledNormalAngles =
                    setOf(AngleArc.positiveBetween(ScreenAngle.Right, ScreenAngle.Right)),
            )
        setContent {
            val backdrop = rememberCanvasBackdrop {}
            Box(
                Modifier.size(64.dp).testTag("profiles").drawBackdrop(
                    backdrop,
                    { RectangleShape },
                ) {
                    fill(Color.Black)
                    highlight(config)
                },
            )
        }
        val pixels = onNodeWithTag("profiles").captureToImage().toPixelMap()
        assertTrue(pixels[32, 3].red > .05f)
        assertEquals(Color.Black, pixels[32, 60])
        assertEquals(Color.Black, pixels[62, 32])
    }
}
