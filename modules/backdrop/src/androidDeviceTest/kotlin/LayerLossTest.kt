package top.ltfan.m3x.backdrop

import android.app.Application
import android.content.ComponentCallbacks2
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import top.ltfan.m3x.backdrop.backdrops.rememberCanvasBackdrop

class LayerLossTest {
    private class Probe : BackdropPrimitive<Probe> {
        var refreshes = 0
        var draws = 0

        override fun bounds(geometry: BackdropGeometry): Rect = geometry.surfaceBounds

        override fun createRenderer(
            resources: BackdropRenderResources,
        ): BackdropPrimitiveRenderer<Probe> =
            object : BackdropPrimitiveRenderer<Probe> {
                override fun refresh() {
                    refreshes++
                }

                override fun draw(
                    scope: DrawScope,
                    primitive: Probe,
                    context: BackdropPrimitiveDrawContext,
                ) {
                    draws++
                    scope.drawRect(Color.Red)
                }
            }
    }

    @Test
    fun hiddenUiRefreshesRetainedRenderingOnceOnNextDraw() = runRenderTest {
        val probe = Probe()
        val mounted = mutableStateOf(true)
        lateinit var app: Application
        setContent {
            app = LocalContext.current.applicationContext as Application
            if (mounted.value) {
                val source = rememberCanvasBackdrop {}
                Box(
                    Modifier.size(48.dp).drawBackdrop(source, { RectangleShape }) {
                        primitive(probe)
                    },
                )
            }
        }
        val before = runOnIdle {
            assertTrue(probe.draws > 0)
            app.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
            app.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
            assertEquals(0, probe.refreshes)
            probe.draws
        }
        runOnIdle {
            assertEquals(1, probe.refreshes)
            assertTrue(probe.draws > before)
            mounted.value = false
        }
        runOnIdle { app.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) }
        runOnIdle { assertEquals(1, probe.refreshes) }
    }
}
