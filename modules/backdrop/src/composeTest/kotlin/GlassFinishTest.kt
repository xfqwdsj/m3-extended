package top.ltfan.m3x.backdrop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue
import top.ltfan.m3x.backdrop.backdrops.rememberCanvasBackdrop
import top.ltfan.m3x.backdrop.effects.BackdropGlassFinish
import top.ltfan.m3x.backdrop.effects.mipOptics
import top.ltfan.m3x.backdrop.highlight.Highlight
import top.ltfan.m3x.backdrop.interaction.InteractionLight
import top.ltfan.m3x.backdrop.interaction.InteractionLighting
import top.ltfan.m3x.backdrop.interaction.ProvideInteractionLighting
import top.ltfan.m3x.backdrop.interaction.interactionLightSource
import top.ltfan.m3x.backdrop.shadow.Shadow

class GlassFinishTest {
    @Test fun analyticGlassRespondsToLight() = verifyGlass(false)

    @Test fun freeformGlassRespondsToLightAtLevelZero() = verifyGlass(true)

    @Test fun sharpGlassClearsLightsAfterRelease() = verifyGlass(false, diffuse = false)

    @Test fun sharpPathClearsLightsAfterRelease() = verifyGlass(true, diffuse = false)

    private fun verifyGlass(generic: Boolean, diffuse: Boolean = true) = runRenderTest {
        if (!isRuntimeShaderSupported()) return@runRenderTest
        val shape =
            if (generic) GenericShape { size, _ -> addOval(Rect(Offset.Zero, size)) }
            else RoundedCornerShape(12.dp)
        setContent {
            ProvideInteractionLighting {
                val backdrop = rememberCanvasBackdrop {
                    drawRect(Color.Black, samplingBounds.topLeft, samplingBounds.size)
                }
                Box(
                    Modifier.size(96.dp)
                        .testTag("glass")
                        .interactionLightSource {
                            InteractionLight.Config(color = Color.Red, radius = 40.dp)
                        }
                        .drawBackdrop(backdrop, { shape }) {
                            mipOptics(
                                current,
                                if (generic) 0f else 3f,
                                lens = BackdropLens.None,
                                blurFill = BackdropBlurFill.None,
                                edgeBleed = BackdropEdgeBleed.None,
                                face = BackdropFace.None,
                                finish =
                                    BackdropGlassFinish(
                                        tint = Color.Blue.copy(alpha = .5f),
                                        lighting = InteractionLighting(1f),
                                        highlight = Highlight.KeyFill(includeDiffuse = diffuse),
                                        shadow = Shadow(4.dp),
                                    ),
                            )
                        },
                )
            }
        }
        val node = onNodeWithTag("glass")
        fun centerColor() =
            node.captureToImage().toPixelMap().let { it[it.width / 2, it.height / 2] }
        val before = centerColor()
        assertTrue(before.blue in 0.45f..0.55f && before.red < .1f, before.toString())
        node.performTouchInput { down(center) }
        waitForIdle()
        val during = centerColor()
        assertTrue(during.red > before.red + .1f, during.toString())
        node.performTouchInput { up() }
        waitForIdle()
        assertTrue(centerColor().red < .1f)
    }
}
