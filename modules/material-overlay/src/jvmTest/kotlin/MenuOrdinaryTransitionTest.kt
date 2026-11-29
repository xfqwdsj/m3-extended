package top.ltfan.m3x.material.overlay

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorPosition
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue
import top.ltfan.m3x.compose.ui.accessibility.AccessibilitySettings
import top.ltfan.m3x.compose.ui.accessibility.LocalAccessibilitySettings
import top.ltfan.m3x.material.bundle.ProvideM3xMaterialRendering
import top.ltfan.m3x.overlay.OverlayHost
import top.ltfan.m3x.overlay.OverlayHostState

class MenuOrdinaryTransitionTest {
    @Test
    fun menuTranslatesScalesAndFadesFromItsAnchor() = verifyOrdinaryMenuMotion(reduceMotion = false)

    @Test
    fun reducedMotionKeepsTheFadeAtSettledGeometry() = verifyOrdinaryMenuMotion(reduceMotion = true)

    private fun verifyOrdinaryMenuMotion(reduceMotion: Boolean) = runComposeUiTest {
        mainClock.autoAdvance = false
        var expanded by mutableStateOf(false)
        setContent {
            ProvideM3xMaterialRendering {
                MaterialTheme(motionScheme = MotionScheme.expressive()) {
                    CompositionLocalProvider(
                        LocalAccessibilitySettings provides
                            AccessibilitySettings(reduceMotion = reduceMotion),
                    ) {
                        Box(Modifier.size(360.dp).background(Color.White).testTag("scene")) {
                            OverlayHost(remember { OverlayHostState() }) {
                                Box(Modifier.size(48.dp).background(Color.Black)) {
                                    OverlayMenu(
                                        expanded = { expanded },
                                        onDismissRequest = { expanded = false },
                                        containerColor = Color.Red,
                                        content = {
                                            Box(Modifier.size(200.dp, 160.dp).testTag("menu-panel"))
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        mainClock.advanceTimeBy(1_000)
        runOnIdle { expanded = true }
        val (openingPixels, opening) = firstRedFrame("scene")
        onNodeWithTag("menu-panel", useUnmergedTree = true).assertExists()
        mainClock.advanceTimeBy(1_000)
        val settledPixels = onNodeWithTag("scene").captureToImage().toPixelMap()
        val settled = settledPixels.redBounds()!!

        if (reduceMotion) {
            assertTrue(abs(opening.width - settled.width) <= 1f, "$opening must start full size")
            assertTrue(
                abs(opening.center.y - settled.center.y) <= 1f,
                "$opening must start in place",
            )
        } else {
            assertTrue(opening.width < settled.width * 0.95f, "$opening must start scaled down")
            assertTrue(opening.center.y < settled.center.y, "$opening must start toward the anchor")
        }
        val openingCenter = openingPixels[opening.center.x.toInt(), opening.center.y.toInt()]
        val settledCenter = settledPixels[settled.center.x.toInt(), settled.center.y.toInt()]
        assertTrue(
            openingCenter.green > settledCenter.green + 0.05f &&
                openingCenter.blue > settledCenter.blue + 0.05f,
            "Ordinary menu motion must fade: $openingCenter vs $settledCenter",
        )
    }

    @Test
    fun floatingActionButtonMenuUsesOrdinarySpatialTransitionWhenSharedIsDisabled() =
        runComposeUiTest {
            mainClock.autoAdvance = false
            var expanded by mutableStateOf(false)
            setContent {
                ProvideM3xMaterialRendering {
                    MaterialTheme(motionScheme = MotionScheme.expressive()) {
                        Box(
                            Modifier.fillMaxSize().background(Color.White).testTag("fab-scene"),
                        ) {
                            OverlayHost(remember { OverlayHostState() }) {
                                Box(Modifier.fillMaxSize()) {
                                    MenuFloatingActionButton(
                                        expanded = { expanded },
                                        onExpandedChange = { expanded = it },
                                        modifier =
                                            Modifier.align(Alignment.BottomEnd)
                                                .padding(80.dp)
                                                .testTag("fab"),
                                        containerColor = Color.Blue,
                                        buttonContent = { Box(Modifier.size(24.dp)) },
                                        menuContent = {
                                            Box(
                                                Modifier.size(180.dp, 140.dp)
                                                    .background(Color.Red)
                                                    .testTag("fab-menu"),
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            mainClock.advanceTimeBy(1_000)
            runOnIdle { expanded = true }
            val (_, opening) = firstRedFrame("fab-scene")
            mainClock.advanceTimeBy(1_000)
            val settled = onNodeWithTag("fab-scene").captureToImage().toPixelMap().redBounds()!!
            assertTrue(
                opening.width < settled.width * 0.95f,
                "$opening must start scaled down when shared transitions are disabled",
            )
        }

    @Test
    fun floatingActionButtonMenuBouncesOpenAndSettlesWithoutAnExitBounce() = runComposeUiTest {
        mainClock.autoAdvance = false
        var expanded by mutableStateOf(false)
        setContent {
            ProvideM3xMaterialRendering {
                MaterialTheme(motionScheme = MotionScheme.expressive()) {
                    Box(
                        Modifier.fillMaxSize().background(Color.White).testTag("bounce-scene"),
                    ) {
                        OverlayHost(remember { OverlayHostState() }) {
                            Box(Modifier.fillMaxSize()) {
                                MenuFloatingActionButton(
                                    expanded = { expanded },
                                    onExpandedChange = { expanded = it },
                                    modifier =
                                        Modifier.align(Alignment.Center).testTag("bounce-fab"),
                                    containerColor = Color.Blue,
                                    buttonContent = { Box(Modifier.size(24.dp)) },
                                    menuContent = {
                                        Box(
                                            Modifier.size(180.dp, 140.dp).background(Color.Red),
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
        mainClock.advanceTimeBy(1_000)

        runOnIdle { expanded = true }
        var widestOpeningFrame = 0f
        repeat(60) {
            mainClock.advanceTimeBy(16)
            onNodeWithTag("bounce-scene").captureToImage().toPixelMap().redBounds()?.let {
                widestOpeningFrame = maxOf(widestOpeningFrame, it.width)
            }
        }
        mainClock.advanceTimeBy(1_000)
        val settled = onNodeWithTag("bounce-scene").captureToImage().toPixelMap().redBounds()!!
        assertTrue(
            widestOpeningFrame > settled.width + 0.5f,
            "Expressive menu entry must overshoot: widest=$widestOpeningFrame settled=$settled",
        )

        runOnIdle { expanded = false }
        var previousWidth = settled.width
        var sawIntermediateWidth = false
        for (frame in 0 until 60) {
            mainClock.advanceTimeBy(16)
            val closing =
                onNodeWithTag("bounce-scene").captureToImage().toPixelMap().redBounds() ?: break
            assertTrue(
                closing.width <= previousWidth + settled.width * 0.025f,
                "Menu exit must not overshoot: previous=$previousWidth current=$closing",
            )
            if (closing.width < settled.width * 0.95f) sawIntermediateWidth = true
            previousWidth = closing.width
        }
        assertTrue(sawIntermediateWidth, "The menu did not animate through its exit")
    }

    @Test
    fun fabMenuKeepsItsAnchorSpacingWhenUpstreamFlipsItAboveTheButton() = runComposeUiTest {
        mainClock.autoAdvance = false
        var expanded by mutableStateOf(false)
        var density = Density(1f)
        setContent {
            density = LocalDensity.current
            ProvideM3xMaterialRendering {
                MaterialTheme(motionScheme = MotionScheme.expressive()) {
                    Box(Modifier.fillMaxSize().background(Color.White)) {
                        OverlayHost(remember { OverlayHostState() }) {
                            Box(Modifier.fillMaxSize().padding(24.dp)) {
                                MenuFloatingActionButton(
                                    expanded = { expanded },
                                    onExpandedChange = { expanded = it },
                                    modifier =
                                        Modifier.align(Alignment.BottomEnd).testTag("gap-fab"),
                                    popupPositionProvider =
                                        MenuDefaults.rememberDropdownMenuPopupPositionProvider(
                                            MenuAnchorPosition.Below,
                                        ),
                                    containerColor = Color.Blue,
                                    buttonContent = { Box(Modifier.size(24.dp)) },
                                    menuContent = {
                                        Box(
                                            Modifier.size(180.dp, 140.dp)
                                                .background(Color.Red)
                                                .testTag("gap-menu"),
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
        mainClock.advanceTimeBy(1_000)
        runOnIdle { expanded = true }
        mainClock.advanceTimeBy(1_000)

        val fabBounds = onNodeWithTag("gap-fab").fetchSemanticsNode().boundsInRoot
        val menuBounds =
            onNodeWithTag("gap-menu", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val actualGap = fabBounds.top - menuBounds.bottom
        val expectedGap =
            with(density) {
                (MenuFloatingActionButtonDefaults.AnchorSpacing + OverlayMenuVerticalPadding).toPx()
            }
        assertTrue(
            abs(actualGap - expectedGap) < 1f,
            "Expected $expectedGap px between the FAB and menu content, was $actualGap",
        )
    }

    private fun ComposeUiTest.firstRedFrame(sceneTag: String): Pair<PixelMap, Rect> {
        repeat(12) {
            mainClock.advanceTimeByFrame()
            val pixels = onNodeWithTag(sceneTag).captureToImage().toPixelMap()
            val bounds = pixels.redBounds()
            if (bounds != null) return pixels to bounds
        }
        error("The menu did not render after it expanded")
    }

    private fun PixelMap.redBounds(): Rect? {
        var left = width
        var top = height
        var right = -1
        var bottom = -1
        for (y in 0 until height) for (x in 0 until width) {
            val color = this[x, y]
            if (color.red > 0.3f && color.red - maxOf(color.green, color.blue) > 0.1f) {
                left = minOf(left, x)
                top = minOf(top, y)
                right = maxOf(right, x)
                bottom = maxOf(bottom, y)
            }
        }
        return if (right >= left && bottom >= top) {
            Rect(left.toFloat(), top.toFloat(), right + 1f, bottom + 1f)
        } else {
            null
        }
    }
}
