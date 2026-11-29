package top.ltfan.m3x.compose.foundation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastRoundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

class GroupedLazyListLayoutTest {
    @Test
    fun itemArrangementSpacingIsNotAppliedTwice() = runComposeUiTest {
        lateinit var state: GroupedLazyListState
        lateinit var density: Density
        setContent {
            density = LocalDensity.current
            state = rememberGroupedLazyListState()
            GroupedLazyColumn(
                modifier = Modifier.height(300.dp),
                state = state,
                itemArrangement = Arrangement.spacedBy(10.dp),
            ) {
                group {
                    repeat(3) { index ->
                        item(key = index) {
                            Box(Modifier.fillMaxWidth().height(40.dp))
                        }
                    }
                }
            }
        }
        waitForIdle()
        val visible = state.layoutInfo.visibleItemsInfo.associateBy { it.key }
        val itemSize = with(density) { 40.dp.roundToPx() }
        val itemSpacing = with(density) { 10.dp.roundToPx() }
        assertEquals(
            itemSize + itemSpacing,
            visible.getValue(1).offset - visible.getValue(0).offset,
        )
        assertEquals(
            itemSize + itemSpacing,
            visible.getValue(2).offset - visible.getValue(1).offset,
        )
    }

    @Test
    fun groupSpacingOverrideReplacesArrangementSpacing() = runComposeUiTest {
        lateinit var state: GroupedLazyListState
        lateinit var density: Density
        setContent {
            density = LocalDensity.current
            state = rememberGroupedLazyListState()
            GroupedLazyColumn(
                modifier = Modifier.height(300.dp),
                state = state,
                groupArrangement = Arrangement.spacedBy(20.dp),
                groupSpacing = { _, _ -> 24.dp },
            ) {
                repeat(2) { groupIndex ->
                    group {
                        item(key = groupIndex) {
                            Box(Modifier.fillMaxWidth().height(40.dp))
                        }
                    }
                }
            }
        }
        waitForIdle()
        val visible = state.layoutInfo.visibleItemsInfo.associateBy { it.key }
        assertEquals(
            with(density) { 40.dp.roundToPx() + 24.dp.roundToPx() },
            visible.getValue(1).offset - visible.getValue(0).offset,
        )
    }

    @Test
    fun negativeItemArrangementSpacingOverlapsItems() = runComposeUiTest {
        lateinit var state: GroupedLazyListState
        lateinit var density: Density
        setContent {
            density = LocalDensity.current
            state = rememberGroupedLazyListState()
            GroupedLazyColumn(
                modifier = Modifier.height(100.dp),
                state = state,
                itemArrangement = Arrangement.spacedBy((-10).dp),
            ) {
                group {
                    repeat(3) { index ->
                        item(key = index) {
                            Box(Modifier.fillMaxWidth().height(40.dp))
                        }
                    }
                }
            }
        }
        waitForIdle()
        val visible = state.layoutInfo.visibleItemsInfo.associateBy { it.key }
        assertEquals(
            with(density) { 40.dp.roundToPx() - 10.dp.roundToPx() },
            visible.getValue(1).offset - visible.getValue(0).offset,
        )
    }

    @Test
    fun defaultCrossAxisAlignmentMatchesLazyColumn() = runComposeUiTest {
        setContent {
            GroupedLazyColumn(modifier = Modifier.width(100.dp).height(100.dp)) {
                group {
                    item {
                        Box(Modifier.width(20.dp).height(40.dp).testTag("aligned-item"))
                    }
                }
            }
        }
        waitForIdle()
        assertEquals(0f, onNodeWithTag("aligned-item").fetchSemanticsNode().boundsInRoot.left)
    }

    @Test
    fun fillParentMaxWidthUsesOfficialRounding() = runComposeUiTest {
        lateinit var state: GroupedLazyListState
        lateinit var density: Density
        setContent {
            density = LocalDensity.current
            state = rememberGroupedLazyListState()
            GroupedLazyRow(
                modifier = Modifier.width(101.dp).height(40.dp),
                state = state,
            ) {
                group {
                    item {
                        Box(Modifier.fillParentMaxWidth(0.5f).fillMaxHeight())
                    }
                }
            }
        }
        waitForIdle()
        val parentWidth = with(density) { 101.dp.roundToPx() }
        assertEquals(
            (parentWidth * 0.5f).fastRoundToInt(),
            state.layoutInfo.visibleItemsInfo.single().size,
        )
    }

    @Test
    fun groupAndItemSpacingStayOutsideItemSizes() = runComposeUiTest {
        lateinit var state: GroupedLazyListState
        lateinit var density: Density
        setContent {
            density = LocalDensity.current
            state = rememberGroupedLazyListState()
            GroupedLazyColumn(
                modifier = Modifier.height(300.dp),
                state = state,
                groupArrangement = Arrangement.spacedBy(20.dp),
                itemArrangement = Arrangement.spacedBy(10.dp),
            ) {
                repeat(2) { groupIndex ->
                    group {
                        repeat(4) { itemIndex ->
                            item(key = "$groupIndex-$itemIndex") {
                                Box(Modifier.fillMaxWidth().height(40.dp))
                            }
                        }
                    }
                }
            }
        }
        waitForIdle()
        val visible = state.layoutInfo.visibleItemsInfo.associateBy { it.key }
        val itemSize = with(density) { 40.dp.roundToPx() }
        val itemSpacing = with(density) { 10.dp.roundToPx() }
        val groupSpacing = with(density) { 20.dp.roundToPx() }
        assertEquals(itemSize, visible.getValue("0-0").size)
        assertEquals(itemSize, visible.getValue("1-0").size)
        assertEquals(
            itemSize + itemSpacing,
            visible.getValue("0-1").offset - visible.getValue("0-0").offset,
        )
        assertEquals(
            itemSize + groupSpacing,
            visible.getValue("1-0").offset - visible.getValue("0-3").offset,
        )
    }

    @Test
    fun onlySpacingInViewportDoesNotReportARealItem() = runComposeUiTest {
        lateinit var state: GroupedLazyListState
        lateinit var scope: CoroutineScope
        lateinit var density: Density
        setContent {
            density = LocalDensity.current
            state = rememberGroupedLazyListState()
            scope = rememberCoroutineScope()
            GroupedLazyColumn(
                modifier = Modifier.height(20.dp),
                state = state,
                itemArrangement = Arrangement.spacedBy(20.dp),
            ) {
                group {
                    item(key = "first") { Box(Modifier.fillMaxWidth().height(20.dp)) }
                    item(key = "second") { Box(Modifier.fillMaxWidth().height(20.dp)) }
                }
            }
        }
        runOnIdle {
            scope.launch {
                state.scrollToItem(index = 0, scrollOffset = with(density) { 20.dp.roundToPx() })
            }
        }
        waitForIdle()
        assertTrue(state.layoutInfo.visibleItemsInfo.isEmpty())
    }

    @Test
    fun groupArrangementPositionsAnUnderfilledList() = runComposeUiTest {
        lateinit var state: GroupedLazyListState
        lateinit var density: Density
        setContent {
            density = LocalDensity.current
            state = rememberGroupedLazyListState()
            GroupedLazyColumn(
                modifier = Modifier.height(200.dp),
                state = state,
                groupArrangement = Arrangement.Center,
            ) {
                group {
                    item(key = "only") { Box(Modifier.fillMaxWidth().height(40.dp)) }
                }
            }
        }
        waitForIdle()
        val item = state.layoutInfo.visibleItemsInfo.single()
        assertEquals(with(density) { 80.dp.roundToPx() }, item.offset)
        assertEquals(with(density) { 40.dp.roundToPx() }, item.size)
    }

    @Test
    fun spacingProvidersRemainMeasurementBoundaries() = runComposeUiTest {
        var itemGap by mutableStateOf(10.dp)
        var groupGap by mutableStateOf(20.dp)
        lateinit var state: GroupedLazyListState
        lateinit var density: Density
        setContent {
            density = LocalDensity.current
            state = rememberGroupedLazyListState()
            GroupedLazyColumn(
                modifier = Modifier.height(300.dp),
                state = state,
                itemSpacing = { _, _ -> itemGap },
                groupSpacing = { _, _ -> groupGap },
            ) {
                repeat(2) { groupIndex ->
                    group {
                        repeat(2) { itemIndex ->
                            item(key = "$groupIndex-$itemIndex") {
                                Box(Modifier.fillMaxWidth().height(40.dp))
                            }
                        }
                    }
                }
            }
        }
        waitForIdle()
        runOnIdle {
            itemGap = 14.dp
            groupGap = 24.dp
        }
        waitForIdle()

        val visible = state.layoutInfo.visibleItemsInfo.associateBy { it.key }
        val itemSize = with(density) { 40.dp.roundToPx() }
        assertEquals(
            itemSize + with(density) { 14.dp.roundToPx() },
            visible.getValue("0-1").offset - visible.getValue("0-0").offset,
        )
        assertEquals(
            itemSize + with(density) { 24.dp.roundToPx() },
            visible.getValue("1-0").offset - visible.getValue("0-1").offset,
        )
    }

    @Test
    fun offscreenItemsAreNotComposed() = runComposeUiTest {
        val composed = mutableSetOf<Any>()
        var disposedCount = 0
        lateinit var state: GroupedLazyListState
        lateinit var scope: CoroutineScope
        setContent {
            state = rememberGroupedLazyListState()
            scope = rememberCoroutineScope()
            GroupedLazyColumn(modifier = Modifier.height(100.dp), state = state) {
                group {
                    items((0 until 100).toList(), key = { it }) { index ->
                        DisposableEffect(index) {
                            composed += index
                            onDispose {
                                composed -= index
                                disposedCount++
                            }
                        }
                        Box(Modifier.fillMaxWidth().height(40.dp))
                    }
                }
            }
        }
        waitForIdle()
        assertTrue(composed.size < 100)
        assertTrue(0 in composed)
        assertTrue(99 !in composed)

        runOnIdle { scope.launch { state.scrollToItem(80) } }
        waitForIdle()
        assertTrue(80 in composed)
        assertTrue(0 !in composed)
        assertTrue(disposedCount > 0)
    }

    @Test
    fun distantKeyStaysAnchoredAfterItemsAreInserted() = runComposeUiTest {
        var values by mutableStateOf((0 until 400).map { "item-$it" })
        lateinit var state: GroupedLazyListState
        lateinit var scope: CoroutineScope
        setContent {
            state = rememberGroupedLazyListState()
            scope = rememberCoroutineScope()
            GroupedLazyColumn(modifier = Modifier.height(100.dp), state = state) {
                group { items(values, key = { it }) { Box(Modifier.fillMaxWidth().height(40.dp)) } }
            }
        }
        runOnIdle { scope.launch { state.scrollToItem(250) } }
        waitForIdle()
        val anchor =
            state.layoutInfo.visibleItemsInfo.first { it.index == state.firstVisibleItemIndex }.key
        val anchorIndex = state.firstVisibleItemIndex

        runOnIdle { values = listOf("inserted") + values }
        waitForIdle()

        assertEquals(
            anchor,
            state.layoutInfo.visibleItemsInfo
                .firstOrNull { it.index == state.firstVisibleItemIndex }
                ?.key,
        )
        assertEquals(anchorIndex + 1, state.firstVisibleItemIndex)
    }

    @Test
    fun horizontalSpacingUsesHorizontalArrangements() = runComposeUiTest {
        lateinit var state: GroupedLazyListState
        lateinit var density: Density
        setContent {
            density = LocalDensity.current
            state = rememberGroupedLazyListState()
            val groupArrangement: Arrangement.Horizontal = Arrangement.spacedBy(20.dp)
            val itemArrangement: Arrangement.Horizontal = Arrangement.spacedBy(10.dp)
            GroupedLazyRow(
                modifier = Modifier.width(300.dp).height(50.dp),
                state = state,
                groupArrangement = groupArrangement,
                itemArrangement = itemArrangement,
            ) {
                repeat(2) { groupIndex ->
                    group {
                        repeat(2) { itemIndex ->
                            item(key = "$groupIndex-$itemIndex") {
                                Box(Modifier.width(40.dp).height(40.dp))
                            }
                        }
                    }
                }
            }
        }
        waitForIdle()
        val visible = state.layoutInfo.visibleItemsInfo.associateBy { it.key }
        val itemSize = with(density) { 40.dp.roundToPx() }
        assertEquals(
            itemSize + with(density) { 10.dp.roundToPx() },
            visible.getValue("0-1").offset - visible.getValue("0-0").offset,
        )
        assertEquals(
            itemSize + with(density) { 20.dp.roundToPx() },
            visible.getValue("1-0").offset - visible.getValue("0-1").offset,
        )
    }

    @Test
    fun emptyGroupsDoNotCreateSpacingBoundaries() = runComposeUiTest {
        lateinit var state: GroupedLazyListState
        lateinit var density: Density
        setContent {
            density = LocalDensity.current
            state = rememberGroupedLazyListState()
            GroupedLazyColumn(
                modifier = Modifier.height(200.dp),
                state = state,
                groupArrangement = Arrangement.spacedBy(20.dp),
            ) {
                group {}
                group { item(key = "first") { Box(Modifier.fillMaxWidth().height(40.dp)) } }
                group {}
                group { item(key = "second") { Box(Modifier.fillMaxWidth().height(40.dp)) } }
            }
        }
        waitForIdle()
        val visible = state.layoutInfo.visibleItemsInfo.associateBy { it.key }
        assertEquals(
            with(density) { 60.dp.roundToPx() },
            visible.getValue("second").offset - visible.getValue("first").offset,
        )
    }
}
