package top.ltfan.m3x.material.backdrop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.TestResult
import top.ltfan.m3x.backdrop.BackdropHost
import top.ltfan.m3x.backdrop.captureBackdrop
import top.ltfan.m3x.backdrop.rememberBackdropLayer
import top.ltfan.m3x.compose.foundation.gestures.DampedDragState
import top.ltfan.m3x.compose.ui.accessibility.AccessibilitySettings
import top.ltfan.m3x.compose.ui.accessibility.LocalAccessibilitySettings
import top.ltfan.m3x.material.FloatingBottomBar
import top.ltfan.m3x.material.FloatingBottomBarRenderer
import top.ltfan.m3x.material.FloatingBottomBarVisuals
import top.ltfan.m3x.material.LocalFloatingBottomBarRenderer
import top.ltfan.m3x.material.MaterialSurfaceEffects
import top.ltfan.m3x.material.bundle.ProvideM3xMaterialRendering
import top.ltfan.m3x.material.items

class FloatingBottomBarInteractionTest {
    @Test
    fun rapidExternalRetouchKeepsPressedStateLtrTouch(): TestResult =
        heldPressCase(LayoutDirection.Ltr, mouse = false)

    @Test
    fun rapidExternalRetouchKeepsPressedStateRtlTouch(): TestResult =
        heldPressCase(LayoutDirection.Rtl, mouse = false)

    @Test
    fun rapidExternalRetouchKeepsPressedStateLtrMouse(): TestResult =
        heldPressCase(LayoutDirection.Ltr, mouse = true)

    @Test
    fun rapidExternalRetouchKeepsPressedStateRtlMouse(): TestResult =
        heldPressCase(LayoutDirection.Rtl, mouse = true)

    @Test
    fun selectionWhileHeldKeepsPressedStateUntilCancelLtrTouch(): TestResult =
        heldPressCase(LayoutDirection.Ltr, mouse = false, selectWhileHeld = true)

    @Test
    fun selectionWhileHeldKeepsPressedStateUntilCancelRtlTouch(): TestResult =
        heldPressCase(LayoutDirection.Rtl, mouse = false, selectWhileHeld = true)

    @Test
    fun selectionWhileHeldKeepsPressedStateUntilReleaseLtrMouse(): TestResult =
        heldPressCase(LayoutDirection.Ltr, mouse = true, selectWhileHeld = true)

    @Test
    fun selectionWhileHeldKeepsPressedStateUntilReleaseRtlMouse(): TestResult =
        heldPressCase(LayoutDirection.Rtl, mouse = true, selectWhileHeld = true)

    private fun heldPressCase(
        direction: LayoutDirection,
        mouse: Boolean,
        selectWhileHeld: Boolean = false,
    ): TestResult = runComposeUiTest {
        var selected by mutableIntStateOf(0)
        var consumeMovement = false
        val selections = mutableListOf<Int>()
        lateinit var dragState: DampedDragState
        val renderer = FloatingBottomBarRenderer { shape ->
            val visuals = BackdropFloatingBottomBarRenderer.appearance(shape)
            object : FloatingBottomBarVisuals by visuals {
                @Composable
                override fun Modifier.indicatorModifier(
                    dampedDragAnimation: DampedDragState,
                    pressFraction: () -> Float,
                    indicatorEffects: MaterialSurfaceEffects?,
                ): Modifier {
                    dragState = dampedDragAnimation
                    return with(visuals) {
                        this@indicatorModifier.indicatorModifier(
                            dampedDragAnimation,
                            pressFraction,
                            indicatorEffects,
                        )
                    }
                }
            }
        }
        setContent {
            ProvideM3xMaterialRendering {
                CompositionLocalProvider(
                    LocalLayoutDirection provides direction,
                    LocalAccessibilitySettings provides AccessibilitySettings(reduceMotion = false),
                    LocalFloatingBottomBarRenderer provides renderer,
                ) {
                    MaterialTheme {
                        val source = rememberBackdropLayer()
                        Box(
                            Modifier.size(360.dp, 160.dp).pointerInput(Unit) {
                                awaitPointerEventScope {
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        if (consumeMovement) event.changes.forEach { it.consume() }
                                    }
                                }
                            },
                        ) {
                            Box(
                                Modifier.fillMaxSize()
                                    .captureBackdrop(source)
                                    .background(Color.White),
                            )
                            BackdropHost(source) {
                                FloatingBottomBar(
                                    selectedTabIndex = selected,
                                    onTabSelected = {
                                        selected = it
                                        selections += it
                                    },
                                    modifier = Modifier.align(Alignment.Center).testTag("bar"),
                                ) {
                                    items(listOf("A", "B", "C")) { Text(it) }
                                }
                            }
                        }
                    }
                }
            }
        }
        waitForIdle()
        val bar = onNodeWithTag("bar")
        val origin = bar.fetchSemanticsNode().boundsInRoot.topLeft
        val second = onNodeWithText("B").fetchSemanticsNode().boundsInRoot.center - origin
        val third = onNodeWithText("C").fetchSemanticsNode().boundsInRoot.center - origin
        val heldPosition = if (selectWhileHeld) second else third
        if (mouse) {
            bar.performMouseInput {
                if (!selectWhileHeld) {
                    moveTo(third)
                    press()
                    release()
                }
                moveTo(heldPosition)
                press()
            }
        } else {
            bar.performTouchInput {
                if (!selectWhileHeld) {
                    down(third)
                    up()
                }
                down(heldPosition)
            }
        }
        if (selectWhileHeld) onNodeWithText("C").performSemanticsAction(SemanticsActions.OnClick)
        waitForIdle()
        runOnIdle {
            assertEquals(listOf(2), selections)
            assertEquals(2, selected)
            assertEquals(selected.toFloat(), dragState.value)
            assertEquals(1f, dragState.pressProgress)
            assertEquals(dragState.pressedScale, dragState.scaleX)
            assertEquals(dragState.pressedScale, dragState.scaleY)
        }
        val cancelGesture = selectWhileHeld && !mouse
        if (cancelGesture) {
            runOnIdle { consumeMovement = true }
            bar.performTouchInput {
                moveBy(Offset(1f, 0f))
                up()
            }
        } else if (mouse) {
            bar.performMouseInput { release() }
        } else {
            bar.performTouchInput { up() }
        }
        waitForIdle()
        runOnIdle {
            val releasedIndex = if (selectWhileHeld && !cancelGesture) 1 else 2
            assertEquals(if (cancelGesture) listOf(2) else listOf(2, releasedIndex), selections)
            assertEquals(releasedIndex, selected)
            assertEquals(selected.toFloat(), dragState.value)
            assertEquals(selected.toFloat(), dragState.targetValue)
            assertEquals(0f, dragState.pressProgress)
            assertEquals(dragState.initialScale, dragState.scaleX)
            assertEquals(dragState.initialScale, dragState.scaleY)
            assertEquals(0f, dragState.velocity)
        }
    }
}
