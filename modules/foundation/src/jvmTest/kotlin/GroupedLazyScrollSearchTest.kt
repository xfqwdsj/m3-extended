package top.ltfan.m3x.compose.foundation

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import kotlin.math.floor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GroupedLazyScrollSearchTest {
    @Test
    fun searchDoesNotScrollPastSinglePixelTargetBeforeSnap() = runComposeUiTest {
        val scroller = LinearScrollScope()
        setContent {
            LaunchedEffect(Unit) {
                scroller.animateGroupedLazyScrollToItem(1, 0, 100, Density(1f))
            }
        }
        waitForIdle()
        assertEquals(1, scroller.firstVisibleItemIndex)
        assertTrue(scroller.positions.all { it <= 1f }, "positions: ${scroller.positions}")
    }

    private class LinearScrollScope : GroupedLazyLayoutScrollScope {
        private var position = 0f
        val positions = mutableListOf<Float>()
        override val firstVisibleItemIndex: Int
            get() = floor(position).toInt()

        override val firstVisibleItemScrollOffset: Int
            get() = 0

        override val lastVisibleItemIndex: Int
            get() = firstVisibleItemIndex

        override val itemCount: Int
            get() = 100

        override fun calculateDistanceTo(targetIndex: Int, targetOffset: Int): Int =
            targetIndex - firstVisibleItemIndex + targetOffset

        override fun snapToItem(index: Int, offset: Int) {
            position = (index + offset).toFloat()
            positions += position
        }

        override fun scrollBy(pixels: Float): Float {
            position += pixels
            positions += position
            return pixels
        }
    }
}
