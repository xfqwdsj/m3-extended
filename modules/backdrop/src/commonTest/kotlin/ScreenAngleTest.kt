package top.ltfan.m3x.backdrop

import kotlin.test.Test
import kotlin.test.assertEquals
import top.ltfan.math.degrees

class ScreenAngleTest {
    @Test
    fun cardinalsFollowPhysicalScreenClockwiseOrder() {
        assertEquals(ScreenAngle.Left, 0.degrees)
        assertEquals(ScreenAngle.Top, 90.degrees)
        assertEquals(ScreenAngle.Right, 180.degrees)
        assertEquals(ScreenAngle.Bottom, 270.degrees)
        assertEquals(90.0, ScreenAngle.Left.positiveDistanceTo(ScreenAngle.Top).degrees, 1e-12)
        assertEquals(270.0, ScreenAngle.Top.positiveDistanceTo(ScreenAngle.Left).degrees, 1e-12)
    }

    @Test
    fun horizontalMirrorSwapsLeftAndRightOnly() {
        assertEquals(ScreenAngle.Right, ScreenAngle.mirror(ScreenAngle.Left))
        assertEquals(ScreenAngle.Top, ScreenAngle.mirror(ScreenAngle.Top))
        assertEquals(ScreenAngle.Left, ScreenAngle.mirror(ScreenAngle.Right))
        assertEquals(ScreenAngle.Bottom, ScreenAngle.mirror(ScreenAngle.Bottom))
    }
}
