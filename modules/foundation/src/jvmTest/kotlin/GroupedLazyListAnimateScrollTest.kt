package top.ltfan.m3x.compose.foundation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

class GroupedLazyListAnimateScrollTest {
    @Test
    fun animateScrollToItemDoesNotPassTheRequestedOffset() = runComposeUiTest {
        val state = GroupedLazyListState()
        lateinit var scope: CoroutineScope
        val observedPositions = mutableListOf<Pair<Int, Int>>()
        setContent {
            scope = rememberCoroutineScope()
            LaunchedEffect(state) {
                snapshotFlow {
                    state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset
                }
                    .collect { observedPositions += it }
            }
            GroupedLazyColumn(modifier = Modifier.height(120.dp), state = state) {
                group {
                    items((0 until 80).toList(), key = { it }) {
                        Box(Modifier.fillMaxWidth().height(40.dp))
                    }
                }
            }
        }
        waitForIdle()

        val targetIndex = 50
        val targetOffset = 7
        runOnIdle { scope.launch { state.animateScrollToItem(targetIndex, targetOffset) } }
        waitForIdle()

        assertEquals(targetIndex, state.firstVisibleItemIndex)
        assertEquals(targetOffset, state.firstVisibleItemScrollOffset)
        assertTrue(
            observedPositions.none { (index, offset) ->
                index > targetIndex || (index == targetIndex && offset > targetOffset)
            },
        )
    }
}
