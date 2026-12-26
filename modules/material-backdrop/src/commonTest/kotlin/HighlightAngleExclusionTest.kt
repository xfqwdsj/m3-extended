package top.ltfan.m3x.material.backdrop

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import top.ltfan.m3x.backdrop.AngleProfile
import top.ltfan.m3x.backdrop.ScreenAngle
import top.ltfan.m3x.backdrop.angleProfile
import top.ltfan.m3x.backdrop.highlight.Highlight
import top.ltfan.m3x.material.MaterialSurfaceEdge
import top.ltfan.math.AngleArc
import top.ltfan.math.degrees

class HighlightAngleExclusionTest {
    @Test
    fun bottomSeamAlwaysUsesThePhysicalBottomNormal() {
        val profiles =
            listOf(
                AngleProfile.constant(1f),
                angleProfile { response(0.degrees, 180.degrees, .5f, 1.5f) },
            )
        for (profile in profiles) {
            val original = Highlight(width = 3.dp, widthProfile = profile)
            val excluded =
                original.excludeEdges(setOf(MaterialSurfaceEdge.Bottom)) as Highlight.Contour
            assertEquals(
                setOf(AngleArc.positiveBetween(ScreenAngle.Bottom, ScreenAngle.Bottom)),
                excluded.disabledNormalAngles,
            )
            assertEquals(excluded, excluded.excludeEdges(setOf(MaterialSurfaceEdge.Bottom)))
        }
    }

    @Test
    fun existingAbsoluteRangesArePreserved() {
        val ranges =
            setOf(
                AngleArc.positiveBetween(350.degrees, 10.degrees),
                AngleArc.positiveBetween(20.degrees, 30.degrees),
                AngleArc.positiveBetween(ScreenAngle.Right, ScreenAngle.Right),
            )
        val edges = setOf(MaterialSurfaceEdge.Bottom)
        val expected = ranges + AngleArc.positiveBetween(ScreenAngle.Bottom, ScreenAngle.Bottom)
        val contour =
            Highlight(disabledNormalAngles = ranges).excludeEdges(edges) as Highlight.Contour
        val fixedBand =
            Highlight.FixedBand(disabledNormalAngles = ranges).excludeEdges(edges)
                as Highlight.FixedBand
        assertEquals(expected, contour.disabledNormalAngles)
        assertEquals(expected, fixedBand.disabledNormalAngles)
    }

    @Test
    fun inactiveHighlightsAreUnchanged() {
        val original = Highlight.Default
        assertSame(original, original.excludeEdges(emptySet()))
        assertSame(Highlight.None, Highlight.None.excludeEdges(setOf(MaterialSurfaceEdge.Bottom)))
        val basic = Highlight.Basic()
        assertSame(basic, basic.excludeEdges(setOf(MaterialSurfaceEdge.Bottom)))
    }
}
