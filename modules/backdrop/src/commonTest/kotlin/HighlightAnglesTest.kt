package top.ltfan.m3x.backdrop

import androidx.compose.ui.geometry.Offset
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import top.ltfan.m3x.backdrop.highlight.Highlight
import top.ltfan.m3x.backdrop.highlight.exclusionWeight
import top.ltfan.math.Angle
import top.ltfan.math.AngleArc
import top.ltfan.math.degrees

class HighlightAnglesTest {
    @Test
    fun disabledRangesAreAbsolutePhysicalNormalAngles() {
        val bottom = AngleArc.positiveBetween(ScreenAngle.Bottom, ScreenAngle.Bottom)
        val contour = Highlight(disabledNormalAngles = setOf(bottom))
        assertEquals(setOf(bottom), contour.disabledNormalAngles)
        assertEquals(0f, exclusionWeight(normal(ScreenAngle.Bottom), contour.disabledNormalAngles))
        assertEquals(1f, exclusionWeight(normal(ScreenAngle.Top), contour.disabledNormalAngles))
    }

    @Test
    fun crossZeroAndFullRangesCoverTheirClosedArcs() {
        val crossZero = AngleArc.positiveBetween(350.degrees, 10.degrees)
        val contour = Highlight(disabledNormalAngles = setOf(crossZero))
        for (angle in listOf(350.degrees, 0.degrees, 10.degrees)) {
            assertEquals(0f, exclusionWeight(normal(angle), contour.disabledNormalAngles))
        }
        assertEquals(1f, exclusionWeight(normal(20.degrees), contour.disabledNormalAngles))

        val full = Highlight(disabledNormalAngles = setOf(AngleArc.Full))
        for (angle in 0..359) {
            assertEquals(0f, exclusionWeight(normal(angle.degrees), full.disabledNormalAngles))
        }
    }

    @Test
    fun shaderValuesContainAbsoluteStartAndClockwiseSweepRadians() {
        val values =
            linkedSetOf(
                    AngleArc.positiveBetween(350.degrees, 10.degrees),
                    AngleArc.positiveBetween(ScreenAngle.Top, ScreenAngle.Top),
                )
                .shaderValues()
        assertEquals(4, values.size)
        assertEquals(350.degrees.radians.toFloat(), values[0], .000001f)
        assertEquals(20.degrees.radians.toFloat(), values[1], .000001f)
        assertEquals(ScreenAngle.Top.radians.toFloat(), values[2], .000001f)
        assertEquals(0f, values[3], .000001f)
    }

    @Test
    fun defaultContourHasNoDisabledRanges() {
        assertTrue(Highlight.Default.disabledNormalAngles.isEmpty())
    }

    private fun normal(angle: Angle): Offset {
        val radians = (angle.radians + PI).toFloat()
        return Offset(cos(radians), sin(radians))
    }
}
