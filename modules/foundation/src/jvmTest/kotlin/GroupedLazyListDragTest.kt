package top.ltfan.m3x.compose.foundation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue

class GroupedLazyListDragTest {
    @Test
    fun verticalListConsumesDragGesture() = runComposeUiTest {
        lateinit var state: GroupedLazyListState
        setContent {
            state = rememberGroupedLazyListState()
            GroupedLazyColumn(
                modifier = Modifier.height(120.dp).testTag("grouped-list"),
                state = state,
            ) {
                group {
                    items((0 until 40).toList(), key = { it }) {
                        Box(Modifier.fillMaxWidth().height(40.dp))
                    }
                }
            }
        }
        waitForIdle()
        assertTrue(state.canScrollForward)
        onNodeWithTag("grouped-list").performTouchInput { swipeUp() }
        waitForIdle()
        assertTrue(state.firstVisibleItemIndex > 0)
    }
}
