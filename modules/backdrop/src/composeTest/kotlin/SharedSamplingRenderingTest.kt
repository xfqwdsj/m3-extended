package top.ltfan.m3x.backdrop

import androidx.compose.foundation.background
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
import top.ltfan.m3x.backdrop.backdrops.LayerBackdrop
import top.ltfan.m3x.backdrop.backdrops.layerBackdrop
import top.ltfan.m3x.backdrop.backdrops.rememberLayerBackdrop
import top.ltfan.m3x.backdrop.effects.mipOptics
import top.ltfan.m3x.backdrop.internal.nestedRenderEffectsMaterialize

class SharedSamplingRenderingTest {
    @Test
    fun twoReceiversAtTheSourceEdgeSurviveProducerRemovalAndRecolor() = runRenderTest {
        if (!isRuntimeShaderSupported()) return@runRenderTest
        val first = mutableStateOf(true)
        val second = mutableStateOf(true)
        val color = mutableStateOf(Color.Red)
        lateinit var source: LayerBackdrop
        setContent {
            source = rememberLayerBackdrop()
            Box(Modifier.size(96.dp)) {
                Box(Modifier.size(96.dp).layerBackdrop(source).background(color.value))
                repeat(2) { i ->
                    if (if (i == 0) first.value else second.value) {
                        Box(
                            Modifier.size(64.dp).testTag("receiver$i").drawBackdrop(
                                source,
                                { RectangleShape },
                            ) {
                                val raw = current
                                // One graph also draws its source, the other only samples it.
                                if (i == 1) replace(image {})
                                mipOptics(
                                    input = raw,
                                    blurRadius = 5f,
                                    lens = BackdropLens.None,
                                    blurFill = BackdropBlurFill.None,
                                    edgeBleed = BackdropEdgeBleed.None,
                                    face = BackdropFace.None,
                                )
                            },
                        )
                    }
                }
            }
        }
        fun checkColor(red: Boolean) {
            val pixels = onNodeWithTag("receiver1").captureToImage().toPixelMap()
            for (y in listOf(2, pixels.height / 2)) for (x in listOf(2, pixels.width / 2)) {
                val c = pixels[x, y]
                assertTrue(c.alpha > .95f && (if (red) c.red else c.blue) > .9f, "($x,$y) $c")
            }
            if (nestedRenderEffectsMaterialize)
                runOnIdle { assertEquals(1, source.recordings.size) }
        }
        checkColor(true)
        runOnIdle {
            first.value = false
            color.value = Color.Blue
        }
        waitForIdle()
        checkColor(false)
        runOnIdle { second.value = false }
        waitForIdle()
        runOnIdle { assertEquals(0, source.recordings.size) }
    }
}
