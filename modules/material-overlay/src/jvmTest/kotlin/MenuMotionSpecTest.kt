package top.ltfan.m3x.material.overlay

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.material3.MotionScheme
import androidx.compose.ui.geometry.Rect
import kotlin.test.Test
import kotlin.test.assertEquals

class MenuMotionSpecTest {
    @Test
    fun menuSharedBoundsBouncesOpenAndUsesFastEffectsWhenCollapsing() {
        val motionScheme = MotionScheme.expressive()
        val opening = motionScheme.menuSharedBoundsSpec(expanded = true) as SpringSpec<Rect>
        val closing = motionScheme.menuSharedBoundsSpec(expanded = false) as SpringSpec<Rect>
        val expectedOpening = motionScheme.slowSpatialSpec<Rect>() as SpringSpec<Rect>
        val expectedClosing = motionScheme.fastEffectsSpec<Rect>() as SpringSpec<Rect>

        assertEquals(expectedOpening.dampingRatio, opening.dampingRatio)
        assertEquals(expectedOpening.stiffness, opening.stiffness)
        assertEquals(Rect.VisibilityThreshold, opening.visibilityThreshold)
        assertEquals(Spring.DampingRatioNoBouncy, closing.dampingRatio)
        assertEquals(expectedClosing.dampingRatio, closing.dampingRatio)
        assertEquals(expectedClosing.stiffness, closing.stiffness)
        assertEquals(Rect.VisibilityThreshold, closing.visibilityThreshold)
    }
}
