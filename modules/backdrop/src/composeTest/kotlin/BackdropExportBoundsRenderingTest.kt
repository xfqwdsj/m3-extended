package top.ltfan.m3x.backdrop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import top.ltfan.m3x.backdrop.backdrops.LayerBackdrop
import top.ltfan.m3x.backdrop.backdrops.rememberCanvasBackdrop
import top.ltfan.m3x.backdrop.backdrops.rememberLayerBackdrop

class BackdropExportBoundsRenderingTest {
    @Test
    fun multipleOutputsKeepIndependentPixelsAndReleaseRemovedTargets() = runRenderTest {
        val publish = mutableStateOf(true)
        lateinit var first: LayerBackdrop
        lateinit var second: LayerBackdrop
        setContent {
            val source = rememberCanvasBackdrop { drawRect(Color.Black) }
            first = rememberLayerBackdrop()
            second = rememberLayerBackdrop()
            Box(Modifier.size(60.dp)) {
                Box(
                    Modifier.size(60.dp).drawBackdrop(source, { RectangleShape }) {
                        fill(Color.Red)
                        if (publish.value) export(first)
                        fill(Color.Blue)
                        export(second)
                        fill(Color.Green)
                    },
                )
                Box(
                    Modifier.size(60.dp).testTag("first").drawBackdrop(first, { RectangleShape }) {
                        source()
                    },
                )
                Box(
                    Modifier.size(24.dp).testTag("second").drawBackdrop(
                        second,
                        { RectangleShape },
                    ) {
                        source()
                    },
                )
            }
        }
        val outer = onNodeWithTag("first").captureToImage().toPixelMap()
        assertEquals(Color.Red, outer[outer.width * 3 / 4, outer.height / 2])
        assertEquals(Color.Blue, onNodeWithTag("second").captureToImage().toPixelMap()[10, 10])
        runOnIdle { publish.value = false }
        waitForIdle()
        runOnIdle { assertEquals(null, first.sourceBounds) }
        assertEquals(Color.Blue, onNodeWithTag("second").captureToImage().toPixelMap()[10, 10])
    }

    @Test
    fun fractionalInsetsExportEveryTouchedPixel() = runRenderTest {
        lateinit var exported: LayerBackdrop
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(2.75f)) {
                val source = rememberCanvasBackdrop { drawRect(Color.Blue) }
                exported = rememberLayerBackdrop()
                Box(Modifier.size(100.dp)) {
                    Box(
                        Modifier.size(100.dp).drawBackdrop(
                            source,
                            { RectangleShape },
                            exportedBackdrop = exported,
                            insets = { BackdropInsets.all(0.3.dp) },
                        ) {
                            fill(Color.Red)
                        },
                    )
                    Box(Modifier.size(50.dp).drawBackdrop(exported, { RectangleShape }))
                }
            }
        }
        waitForIdle()
        runOnIdle {
            assertEquals(Rect(0f, 0f, 277f, 277f), exported.sourceBounds)
        }
    }
}
