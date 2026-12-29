package top.ltfan.m3x.material.backdrop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import top.ltfan.m3x.backdrop.BackdropHost
import top.ltfan.m3x.backdrop.captureBackdrop
import top.ltfan.m3x.backdrop.rememberBackdropLayer
import top.ltfan.m3x.material.FloatingBottomBar
import top.ltfan.m3x.material.bundle.ProvideM3xMaterialRendering
import top.ltfan.m3x.material.item
import top.ltfan.m3x.material.overlay.MaterialOverlay
import top.ltfan.m3x.overlay.OverlayHandle
import top.ltfan.m3x.overlay.OverlayHost
import top.ltfan.m3x.overlay.OverlayHostState

class FloatingBottomBarStackRebuildRenderingTest {
    private data class FramePixels(
        val pageStripeA: Int,
        val pageStripeB: Int,
        val barA: Int,
        val barB: Int,
        val pageAtBar: Int,
    )

    private fun createScene(epoch: MutableIntState): ImageComposeScene {
        @Suppress("UNCHECKED_CAST")
        val epochLocal =
            Class.forName("top.ltfan.m3x.backdrop.BackdropRenderDefaultsKt")
                .getDeclaredMethod("getLocalBackdropRenderEpoch")
                .invoke(null) as ProvidableCompositionLocal<Int>
        return ImageComposeScene(
            width = 360,
            height = 240,
            content = {
                ProvideM3xMaterialRendering {
                    CompositionLocalProvider(epochLocal provides epoch.intValue) {
                        MaterialTheme {
                            val page = rememberBackdropLayer()
                            val overlayHost = remember { OverlayHostState() }
                            val barEntry = remember { OverlayHandle() }
                            BackdropHost(page) {
                                OverlayHost(overlayHost) {
                                    Box(Modifier.fillMaxSize()) {
                                        Canvas(Modifier.fillMaxSize().captureBackdrop(page)) {
                                            val stripe = 14.dp.toPx()
                                            var x = 0f
                                            var index = 0
                                            while (x < size.width) {
                                                drawRect(
                                                    color =
                                                        if (index++ % 2 == 0) Color.Green
                                                        else Color.Blue,
                                                    topLeft = Offset(x, 0f),
                                                    size = Size(stripe, size.height),
                                                )
                                                x += stripe
                                            }
                                        }
                                        MaterialOverlay(barEntry, modal = false) {
                                            Box(Modifier.fillMaxSize()) {
                                                FloatingBottomBar(
                                                    selectedTabIndex = 0,
                                                    onTabSelected = {},
                                                    indicatorEffects = backdropIndicatorEffects {},
                                                    modifier =
                                                        Modifier.align(Alignment.BottomCenter),
                                                ) {
                                                    item { Text("Home") }
                                                    item { Text("Search") }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
        )
    }

    private fun renderPixels(scene: ImageComposeScene, timeNanos: Long): FramePixels {
        scene.render(timeNanos).use { image ->
            val info = ImageInfo(360, 240, ColorType.N32, ColorAlphaType.PREMUL, ColorSpace.sRGB)
            Bitmap().use { bitmap ->
                check(bitmap.allocPixels(info))
                check(image.readPixels(bitmap, 0, 0))
                return FramePixels(
                    pageStripeA = bitmap.getColor(35, 80),
                    pageStripeB = bitmap.getColor(45, 80),
                    pageAtBar = bitmap.getColor(35, 205),
                    barA = bitmap.getColor(130, 205),
                    barB = bitmap.getColor(210, 205),
                )
            }
        }
    }

    @Test
    fun stationaryGlassTracksEveryBackgroundFrame() = checkBackgroundFrames { color ->
        Box(Modifier.fillMaxSize().background(color.value))
    }

    @Test
    fun stationaryGlassTracksEveryDrawFrame() = checkBackgroundFrames { color ->
        Canvas(Modifier.fillMaxSize()) { drawRect(color.value) }
    }

    @Test
    fun stationaryGlassTracksEveryAlphaFrame() = checkBackgroundFrames { color ->
        Box(Modifier.fillMaxSize().background(Color.Red))
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer { alpha = if (color.value == Color.Blue) 1f else 0f }
                .background(Color.Blue),
        )
    }

    private fun checkBackgroundFrames(background: @Composable (State<Color>) -> Unit) {
        val color = mutableStateOf(Color.Red)
        val scene =
            ImageComposeScene(
                width = 360,
                height = 240,
                content = {
                    ProvideM3xMaterialRendering {
                        MaterialTheme {
                            val page = rememberBackdropLayer()
                            BackdropHost(page) {
                                Box(Modifier.fillMaxSize()) {
                                    Box(
                                        Modifier.fillMaxSize()
                                            .captureBackdrop(page)
                                            .graphicsLayer {},
                                    ) {
                                        background(color)
                                    }
                                    BackdropSurface(
                                        modifier =
                                            Modifier.align(Alignment.BottomCenter)
                                                .fillMaxWidth()
                                                .height(72.dp),
                                        material = BackdropPresets.liquidGlass().control,
                                    ) {}
                                }
                            }
                        }
                    }
                },
            )
        try {
            repeat(12) { renderPixels(scene, it * 16_000_000L) }
            repeat(8) { frame ->
                val red = frame % 2 != 0
                color.value = if (red) Color.Red else Color.Blue
                Snapshot.sendApplyNotifications()
                val pixels = renderPixels(scene, (12 + frame) * 16_000_000L)
                for (pixel in listOf(pixels.pageStripeA, pixels.barA, pixels.barB)) {
                    assertEquals(
                        red,
                        (pixel ushr 16 and 0xff) > (pixel and 0xff),
                        "frame $frame $pixels",
                    )
                }
            }
        } finally {
            scene.close()
        }
    }

    @Test
    fun glassTracksScrollingContent() {
        val scroll = LazyListState()
        fun redDominates(pixel: Int) = (pixel ushr 16 and 0xff) > (pixel and 0xff)
        val scene =
            ImageComposeScene(
                width = 360,
                height = 240,
                content = {
                    ProvideM3xMaterialRendering {
                        MaterialTheme {
                            val page = rememberBackdropLayer()
                            BackdropHost(page) {
                                Box(Modifier.fillMaxSize()) {
                                    Box(Modifier.fillMaxSize().captureBackdrop(page)) {
                                        LazyColumn(state = scroll) {
                                            items(40) { index ->
                                                Canvas(Modifier.fillMaxWidth().height(64.dp)) {
                                                    drawRect(
                                                        if (index % 2 == 0) Color.Red
                                                        else Color.Blue,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    FloatingBottomBar(
                                        selectedTabIndex = 0,
                                        onTabSelected = {},
                                        modifier = Modifier.align(Alignment.BottomCenter),
                                    ) {
                                        item { Text("Home") }
                                        item { Text("Search") }
                                    }
                                }
                            }
                        }
                    }
                },
            )
        try {
            repeat(15) { renderPixels(scene, it * 16_000_000L) }
            repeat(32) { frame ->
                if (frame < 24) scroll.dispatchRawDelta(if (frame == 0) 56f else 32f)
                Snapshot.sendApplyNotifications()
                (val barA, val barB, val pageAtBar) =
                    renderPixels(scene, (15 + frame) * 16_000_000L)
                val offset = 56 + minOf(frame, 23) * 32
                val expectedRed = (205 + offset) / 64 % 2 == 0
                assertEquals(expectedRed, redDominates(pageAtBar), "Page at frame $frame")
                assertEquals(expectedRed, redDominates(barA), "First tab at frame $frame")
                assertEquals(expectedRed, redDominates(barB), "Second tab at frame $frame")
            }
        } finally {
            scene.close()
        }
    }

    @Test
    fun floatingBottomBarInStackSamplesOnlyLayersBelowItAcrossRebuild() {
        val epoch = mutableIntStateOf(0)
        val scene = createScene(epoch)
        try {
            var warmed = FramePixels(0, 0, 0, 0, 0)
            repeat(24) { frame ->
                warmed = renderPixels(scene, frame * 16_000_000L)
            }
            assertNotEquals(
                warmed.pageStripeA,
                warmed.pageStripeB,
                "Page capture should retain stripe contrast",
            )

            epoch.intValue++
            Snapshot.sendApplyNotifications()
            repeat(5) { frame ->
                assertEquals(
                    warmed,
                    renderPixels(scene, (frame + 24) * 16_000_000L),
                    "Stacked FloatingBottomBar pixels changed during rebuild frame $frame",
                )
            }
        } finally {
            scene.close()
        }
    }

    @Test
    fun pressedFloatingBottomBarKeepsSamplingLayersBelowItAcrossRebuild() {
        val epoch = mutableIntStateOf(0)
        val scene = createScene(epoch)
        try {
            var beforePress = FramePixels(0, 0, 0, 0, 0)
            repeat(24) { frame ->
                beforePress = renderPixels(scene, frame * 16_000_000L)
            }

            scene.sendPointerEvent(
                PointerEventType.Press,
                Offset(130f, 205f),
                timeMillis = 400,
                button = PointerButton.Primary,
                type = PointerType.Touch,
            )
            scene.sendPointerEvent(
                PointerEventType.Move,
                Offset(130f, 205f),
                timeMillis = 417,
                type = PointerType.Touch,
            )
            var stablePress = beforePress
            repeat(30) { frame ->
                stablePress = renderPixels(scene, (frame + 24) * 16_000_000L)
            }
            assertNotEquals(
                beforePress.barA,
                stablePress.barA,
                "Pressing the selected tab should change its indicator pixels",
            )

            epoch.intValue++
            Snapshot.sendApplyNotifications()
            repeat(5) { frame ->
                assertEquals(
                    stablePress,
                    renderPixels(scene, (frame + 54) * 16_000_000L),
                    "Pressed FloatingBottomBar pixels changed during rebuild frame $frame",
                )
            }
        } finally {
            scene.close()
        }
    }
}
