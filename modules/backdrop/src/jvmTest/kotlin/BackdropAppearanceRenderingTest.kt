package top.ltfan.m3x.backdrop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue
import top.ltfan.m3x.backdrop.backdrops.rememberCanvasBackdrop
import top.ltfan.m3x.backdrop.highlight.Highlight
import top.ltfan.m3x.backdrop.highlight.HighlightLight
import top.ltfan.m3x.backdrop.interaction.InteractionLighting
import top.ltfan.m3x.backdrop.shadow.InnerShadow
import top.ltfan.m3x.backdrop.shadow.Shadow
import top.ltfan.math.degrees

class BackdropAppearanceRenderingTest {
    @Test
    fun parameterDefaultsAndNestedProvidersRetainIndependentFields() = runRenderTest {
        lateinit var root: BackdropStyle
        lateinit var child: BackdropStyle
        val parent = BackdropStyle { blur = { BackdropBlur.Uniform(8.dp) } }
        val inner: () -> InnerShadow = { InnerShadow.Default }
        setContent {
            root = LocalBackdropStyle.current
            ProvideBackdropStyle(parent) {
                ProvideBackdropStyle(BackdropStyle { innerShadow = inner }) {
                    child = LocalBackdropStyle.current
                }
            }
        }
        waitForIdle()
        assertSame(BackdropStyle.Default, root)
        assertSame(Highlight.Default, root.highlight!!.invoke())
        assertSame(Shadow.Default, root.shadow!!.invoke())
        assertSame(InnerShadow.None, root.innerShadow!!.invoke())
        assertSame(parent.blur, child.blur)
        assertSame(BackdropStyle.Default.highlight, child.highlight)
        assertSame(BackdropStyle.Default.shadow, child.shadow)
        assertSame(inner, child.innerShadow)
        assertEquals(BackdropBlur.None, BackdropStyle.NoEffects.blur!!.invoke())
    }

    @Test
    fun angularWidthSelectsThePhysicalTopBevel() = runRenderTest {
        setContent {
            val source = rememberCanvasBackdrop { drawRect(Color.Black) }
            Box(
                Modifier.size(80.dp).testTag("angular").drawBackdrop(source, { RectangleShape }) {
                    surface {
                        highlight {
                            width = 10.dp
                            height = 10.dp
                            lights =
                                listOf(
                                    HighlightLight(ScreenAngle.Bottom),
                                    HighlightLight(ScreenAngle.Top),
                                )
                            environmentGain = 0f
                            widthProfile = angleProfile { response(45.degrees, 135.degrees, 1f) }
                        }
                    }
                },
            )
        }
        val pixels = onNodeWithTag("angular").captureToImage().toPixelMap()
        assertTrue(pixels[40, 1].red > .01f, "top contour remains visible")
        assertTrue(pixels[40, 79].red < .01f, "relative zero disables the bottom contour")
        assertTrue(pixels[1, 40].red < .01f, "undefined left width disables its contour")
    }

    @Test
    fun sharedModifierLooksUpAppearanceAtEachUsePosition() = runRenderTest {
        setContent {
            val source = rememberCanvasBackdrop { drawRect(Color.White) }
            val modifier =
                Modifier.size(40.dp).drawBackdrop(source, { RectangleShape }) { surface {} }
            Row {
                ProvideBackdropStyle(
                    BackdropStyle.NoEffects { fill = { BackdropFill(Color.Red) } },
                ) {
                    Box(modifier.testTag("red"))
                }
                ProvideBackdropStyle(
                    BackdropStyle.NoEffects { fill = { BackdropFill(Color.Blue) } },
                ) {
                    Box(modifier.testTag("blue"))
                }
            }
        }
        assertTrue(onNodeWithTag("red").captureToImage().toPixelMap()[20, 20].red > .98f)
        assertTrue(onNodeWithTag("blue").captureToImage().toPixelMap()[20, 20].blue > .98f)
    }

    @Test
    fun delayedFillUpdatesWithoutRecomposingAndNoneRemainsExplicit() = runRenderTest {
        val color = mutableStateOf(Color.Red)
        var compositions = 0
        setContent {
            val source = rememberCanvasBackdrop { drawRect(Color.White) }
            SideEffect { compositions++ }
            ProvideBackdropStyle(BackdropStyle.NoEffects { fill = { BackdropFill(color.value) } }) {
                Box(
                    Modifier.size(40.dp).testTag("surface").drawBackdrop(
                        source,
                        { RectangleShape },
                    ) {
                        surface {}
                    },
                )
            }
        }
        assertTrue(onNodeWithTag("surface").captureToImage().toPixelMap()[20, 20].red > .98f)
        val before = compositions
        runOnIdle { color.value = Color.Blue }
        waitForIdle()
        assertTrue(onNodeWithTag("surface").captureToImage().toPixelMap()[20, 20].blue > .98f)
        assertEquals(before, compositions)
        assertEquals(Highlight.None, BackdropStyle.NoEffects.highlight!!.invoke())
        assertEquals(Shadow.None, BackdropStyle.NoEffects.shadow!!.invoke())
        assertEquals(InnerShadow.None, BackdropStyle.NoEffects.innerShadow!!.invoke())
    }

    @Test
    fun fullyExplicitAppearanceDoesNotSubscribeToStyleReplacement() = runRenderTest {
        val style = mutableStateOf(BackdropStyle.NoEffects)
        var calls = 0
        setContent {
            val source = rememberCanvasBackdrop { drawRect(Color.White) }
            val modifier =
                remember(source) {
                    Modifier.size(40.dp).testTag("surface").drawBackdrop(
                        source,
                        { RectangleShape },
                        insets = { BackdropInsets.None },
                    ) {
                        surface {
                            effects {}
                            fill(Color.Red)
                            paintSurface { calls++ }
                            highlight(Highlight.None)
                            shadow(Shadow.None)
                            innerShadow(InnerShadow.None)
                            interactionLight(InteractionLighting.None)
                        }
                    }
                }
            CompositionLocalProvider(LocalBackdropStyle provides style.value) { Box(modifier) }
        }
        waitForIdle()
        val before = calls
        runOnIdle { style.value = BackdropStyle.NoEffects { fill = { BackdropFill(Color.Blue) } } }
        waitForIdle()
        assertEquals(before, calls)
        assertTrue(onNodeWithTag("surface").captureToImage().toPixelMap()[20, 20].red > .98f)
    }
}
