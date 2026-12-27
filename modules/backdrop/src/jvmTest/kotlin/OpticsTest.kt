package top.ltfan.m3x.backdrop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue
import top.ltfan.m3x.backdrop.backdrops.rememberCanvasBackdrop
import top.ltfan.m3x.backdrop.effects.BackdropGlassFinish
import top.ltfan.m3x.backdrop.effects.optics

class OpticsTest {
    private fun graph() =
        BackdropRenderScope(Density(2f), Size(60f, 40f), RectangleShape, LayoutDirection.Ltr)

    private fun BackdropRenderScope.passes() =
        graph.filterIsInstance<RenderImageNode.DeferredPrimitive>()

    @Test
    fun orderedGlassAndDecorationsUseOnePrimitive() {
        val graph = graph()
        val start = graph.current
        graph.optics { face(BackdropFace.None) }
        assertSame(start, graph.current)
        graph.optics(finish = BackdropGlassFinish(tint = Color.White)) {
            blur(BackdropBlur.Uniform(5.dp))
            lens(BackdropLens.Regular)
            blurFill(BackdropBlurFill(8.dp, normal = 1f))
            face(BackdropFace(saturation = 1.2f))
            edgeBleed(BackdropEdgeBleed.Regular)
        }
        assertSame(start, graph.passes().single().possibleInputs.single())
        assertFailsWith<IllegalArgumentException> { graph.optics(graph().input) {} }
    }

    @Test
    fun reverseOrderAndRepeatedStagesReadPrecedingResults() {
        val graph = graph()
        graph.optics {
            face(BackdropFace(saturation = 1.2f))
            blur(BackdropBlur.Uniform(2.dp))
            lens(BackdropLens.Regular)
            lens(BackdropLens.Clear)
        }
        val passes = graph.passes()
        assertEquals(3, passes.size)
        assertSame(graph.input, passes.first().possibleInputs.single())
        for ((first, second) in passes.zipWithNext()) {
            val input = second.possibleInputs.single().index
            assertTrue(
                input in graph.graph.indexOf(first) until graph.graph.indexOf(second),
            )
        }
    }

    @Test
    fun repeatedFacesPreserveDeclaredColorOrder() = runRenderTest {
        val red = BackdropFace(fill = Color.Red)
        val blue = BackdropFace(fill = Color.Blue.copy(alpha = .5f))
        setContent {
            val source = rememberCanvasBackdrop {
                drawRect(Color.Green, samplingBounds.topLeft, samplingBounds.size)
            }
            Column {
                repeat(2) { index ->
                    Box(
                        Modifier.size(40.dp).testTag("order$index").drawBackdrop(
                            source,
                            { RectangleShape },
                        ) {
                            optics {
                                face(if (index == 0) red else blue)
                                face(if (index == 0) blue else red)
                            }
                        },
                    )
                }
            }
        }
        val mixed = onNodeWithTag("order0").captureToImage().toPixelMap()[20, 20]
        val solid = onNodeWithTag("order1").captureToImage().toPixelMap()[20, 20]
        assertTrue(mixed.red > .35f && mixed.blue > .35f && mixed.green < .05f, "$mixed")
        assertTrue(solid.red > .95f && solid.blue < .05f, "$solid")
    }

    @Test
    fun darkOpticsMayExplicitlyDisableInheritedProcessing() {
        val light = BackdropOptics(face = BackdropFace(saturation = 1.3f))
        val parent = BackdropStyle { optics = { dark -> if (dark) BackdropOptics.None else light } }
        val child = BackdropStyle { appearanceDark = { true } }
        val resolved = child.resolveAgainst(parent)
        assertSame(light, resolved.optics(false))
        assertSame(BackdropOptics.None, resolved.optics(resolved.appearanceDark()))
        assertSame(BackdropOptics.None, BackdropStyleResolver(child) { parent }.optics())
        assertSame(BackdropBlur.None, child.blur())
    }
}
