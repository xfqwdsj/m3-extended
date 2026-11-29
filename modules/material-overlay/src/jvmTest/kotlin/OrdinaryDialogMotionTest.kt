package top.ltfan.m3x.material.overlay

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import top.ltfan.m3x.compose.animation.LocalBlurAnimationEnabled
import top.ltfan.m3x.compose.ui.accessibility.AccessibilitySettings
import top.ltfan.m3x.compose.ui.accessibility.LocalAccessibilitySettings
import top.ltfan.m3x.overlay.OverlayHost
import top.ltfan.m3x.overlay.OverlayHostState

class OrdinaryDialogMotionTest {
    @Test fun ordinaryDialogEntersAndExitsUpward() = verifyDialogMotion(reduceMotion = false)

    @Test fun reducedMotionFadesTheDialogInPlace() = verifyDialogMotion(reduceMotion = true)

    private fun verifyDialogMotion(reduceMotion: Boolean) = runComposeUiTest {
        mainClock.autoAdvance = false
        var visible by mutableStateOf(false)
        var density = Density(1f)
        val motion =
            object : MotionScheme by MotionScheme.expressive() {
                override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> =
                    tween(400, easing = LinearEasing)

                override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> =
                    tween(320, easing = LinearEasing)
            }
        setContent {
            density = LocalDensity.current
            MaterialTheme(motionScheme = motion) {
                CompositionLocalProvider(
                    LocalAccessibilitySettings provides
                        AccessibilitySettings(reduceMotion = reduceMotion),
                    LocalBlurAnimationEnabled provides false,
                ) {
                    Box(Modifier.size(200.dp).background(Color.Black).testTag("dialog-scene")) {
                        OverlayHost(remember { OverlayHostState() }) {
                            OverlayDialog(
                                onDismissRequest = { visible = false },
                                visible = { visible },
                                properties =
                                    OverlayDialogProperties(
                                        usePlatformDefaultWidth = false,
                                        usePlatformInsets = false,
                                        scrimColor = Color.Transparent,
                                    ),
                            ) {
                                Box(Modifier.size(80.dp).background(Color.Red))
                            }
                        }
                    }
                }
            }
        }

        runOnIdle { visible = true }
        val entering = dialogFrames(28)
        val settled = entering.last()
        runOnIdle { visible = false }
        val exiting = dialogFrames(24)
        assertTrue(entering.first().red < settled.red - 0.1f)
        assertTrue(exiting.last().red < settled.red - 0.1f)
        assertTrue((entering + exiting).all { abs(it.height - settled.height) <= 1 })

        if (reduceMotion) {
            assertTrue((entering + exiting).all { it.top == settled.top })
        } else {
            val enterDelta = with(density) { (entering.first().top - settled.top).toDp() }
            val exitDelta = with(density) { (exiting.last().top - settled.top).toDp() }
            assertTrue(
                enterDelta in 16.dp..21.dp,
                "First visible frame was $enterDelta below center",
            )
            assertTrue(
                exitDelta in (-11).dp..(-8).dp,
                "Last visible frame was $exitDelta below center",
            )
        }
    }

    private fun ComposeUiTest.dialogFrames(count: Int): List<PanelFrame> =
        List(count) {
                mainClock.advanceTimeByFrame()
                val pixels = onNodeWithTag("dialog-scene").captureToImage().toPixelMap()
                val center = pixels.width / 2
                val top = (0 until pixels.height).firstOrNull { pixels[center, it].red > 0.05f }
                top?.let {
                    val bottom =
                        (pixels.height - 1 downTo top).first { pixels[center, it].red > 0.05f }
                    PanelFrame(top, bottom - top + 1, pixels[center, (top + bottom) / 2].red)
                }
            }
            .filterNotNull()

    private data class PanelFrame(val top: Int, val height: Int, val red: Float)
}
