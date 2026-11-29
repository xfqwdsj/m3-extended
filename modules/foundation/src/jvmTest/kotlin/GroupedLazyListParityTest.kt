package top.ltfan.m3x.compose.foundation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

class GroupedLazyListParityTest {
    @Test
    fun nextStickyHeaderInSameGroupPushesPreviousHeader() = runComposeUiTest {
        val state = GroupedLazyListState(1, 50)
        setContent {
            GroupedLazyColumn(Modifier.height(160.dp), state) {
                group {
                    stickyHeader("first") { Box(Modifier.fillMaxWidth().height(20.dp)) }
                    item { Box(Modifier.fillMaxWidth().height(60.dp)) }
                    stickyHeader("next") { Box(Modifier.fillMaxWidth().height(20.dp)) }
                    repeat(10) { item { Box(Modifier.fillMaxWidth().height(40.dp)) } }
                }
            }
        }
        waitForIdle()
        val headers = state.layoutInfo.visibleItemsInfo.associateBy { it.key }
        assertEquals(
            headers.getValue("next").offset - headers.getValue("first").size,
            headers.getValue("first").offset,
        )
    }

    @Test
    fun reverseUnderfilledTopMatchesOfficialTop() = runComposeUiTest {
        val state = GroupedLazyListState()
        var officialOffset = -1
        setContent {
            val official = rememberLazyListState()
            Box {
                GroupedLazyColumn(
                    Modifier.height(160.dp),
                    state,
                    reverseLayout = true,
                    groupArrangement = Arrangement.Top,
                ) {
                    item { Box(Modifier.fillMaxWidth().height(20.dp)) }
                }
                LazyColumn(
                    Modifier.height(160.dp),
                    official,
                    reverseLayout = true,
                    verticalArrangement = Arrangement.Top,
                ) {
                    item { Box(Modifier.fillMaxWidth().height(20.dp)) }
                }
            }
            LaunchedEffect(official.layoutInfo) {
                officialOffset = official.layoutInfo.visibleItemsInfo.singleOrNull()?.offset ?: -1
            }
        }
        waitForIdle()
        assertEquals(officialOffset, state.layoutInfo.visibleItemsInfo.single().offset)
    }

    @Test
    fun reverseUnderfilledDefaultMatchesOfficialDefault() = runComposeUiTest {
        val state = GroupedLazyListState()
        var officialOffset = -1
        setContent {
            val official = rememberLazyListState()
            Box {
                GroupedLazyColumn(
                    Modifier.height(160.dp),
                    state,
                    reverseLayout = true,
                ) {
                    item { Box(Modifier.fillMaxWidth().height(20.dp)) }
                }
                LazyColumn(
                    Modifier.height(160.dp),
                    official,
                    reverseLayout = true,
                ) {
                    item { Box(Modifier.fillMaxWidth().height(20.dp)) }
                }
            }
            LaunchedEffect(official.layoutInfo) {
                officialOffset = official.layoutInfo.visibleItemsInfo.singleOrNull()?.offset ?: -1
            }
        }
        waitForIdle()
        assertEquals(officialOffset, state.layoutInfo.visibleItemsInfo.single().offset)
    }

    @Test
    fun afterPaddingContributesToViewportVisibility() = runComposeUiTest {
        val state = GroupedLazyListState()
        setContent {
            GroupedLazyColumn(
                Modifier.height(100.dp),
                state,
                contentPadding = PaddingValues(bottom = 20.dp),
            ) {
                group {
                    repeat(20) { index ->
                        item(key = index) { Box(Modifier.fillMaxWidth().height(10.dp)) }
                    }
                }
            }
        }
        waitForIdle()
        assertEquals((0 until 10).toList(), state.layoutInfo.visibleItemsInfo.map { it.key })
    }

    @Test
    fun verticalAnimatorPositionUsesMainAxisArgument() = runComposeUiTest {
        val state = GroupedLazyListState()
        setContent {
            GroupedLazyColumn(Modifier.height(160.dp), state) {
                item { Box(Modifier.fillMaxWidth().height(20.dp)) }
            }
        }
        waitForIdle()
        runOnIdle {
            val item = state.layoutInfo.visibleItemsInfo.single() as GroupedLazyListMeasuredItem
            item.position(
                horizontalAxisOffset = 100,
                verticalAxisOffset = 7,
                layoutWidth = 200,
                layoutHeight = 160,
            )
            assertEquals(100, item.offset)
        }
    }

    @Test
    fun placementOnlyScrollEvictsItemWhenItsRealBoundsLeaveTheViewport() = runComposeUiTest {
        val state = GroupedLazyListState(firstVisibleItemScrollOffset = 10)
        setContent {
            GroupedLazyColumn(
                Modifier.height(100.dp),
                state,
                itemArrangement = Arrangement.spacedBy(60.dp),
            ) {
                group {
                    repeat(10) { index ->
                        item(key = index) { Box(Modifier.fillMaxWidth().height(20.dp)) }
                    }
                }
            }
        }
        waitForIdle()
        runOnIdle { state.dispatchRawDelta(20f) }
        waitForIdle()
        assertEquals(listOf(1), state.layoutInfo.visibleItemsInfo.map { it.key })
    }
}
